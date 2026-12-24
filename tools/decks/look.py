"""A plain look at a console's model from some sides: python3 look.py model.glb out.png"""
import sys, json, struct, runpy
import numpy as np, moderngl
from PIL import Image
import trimesh
s = trimesh.load(sys.argv[1]); hide = sys.argv[3].split(",") if len(sys.argv) > 3 else []
V=[];N=[];C=[]
for n in s.graph.nodes_geometry:
    if any(h and h in n for h in hide): continue
    t,g=s.graph[n]; m=s.geometry[g].copy(); m.apply_transform(t); c=np.array(m.visual.material.baseColorFactor if m.visual.material.baseColorFactor is not None else [200]*4)[:3]/255.; 
    v=m.triangles.reshape(-1,3); q=np.repeat(m.face_normals,3,0); V.append(v);N.append(q);C.append(np.tile(c,(len(v),1)))
A=np.concatenate([np.concatenate(V),np.concatenate(N),np.concatenate(C)],1).astype("f4")
ctx=moderngl.create_standalone_context(backend="egl"); p=ctx.program(vertex_shader="#version 330\nuniform mat4 m;in vec3 a,b,c;out vec3 n,k;void main(){gl_Position=m*vec4(a,1);n=b;k=c;}",fragment_shader="#version 330\nuniform vec3 e;in vec3 n,k;out vec4 o;void main(){vec3 q=normalize(n);if(dot(q,e)<0.)q=-q;o=vec4(pow(k*(.35+.75*max(dot(q,normalize(vec3(.4,.8,.6))),0.)),vec3(1/1.6)),1);}")
va=ctx.vertex_array(p,[(ctx.buffer(A.tobytes()),"3f 3f 3f","a","b","c")]); W,H=700,480; f=ctx.simple_framebuffer((W,H)); out=Image.new("RGB",(W*2,H*2)); mid=(A[:,:3].min(0)+A[:,:3].max(0))/2; r=np.linalg.norm(A[:,:3].max(0)-A[:,:3].min(0))/2
for i,(yaw,tilt) in enumerate(((-20,28),(0,89),(0,2),(30,50))):
    y,t=np.radians(yaw),np.radians(tilt); Y=np.array([[np.cos(y),0,np.sin(y)],[0,1,0],[-np.sin(y),0,np.cos(y)]]); X=np.array([[1,0,0],[0,np.cos(t),-np.sin(t)],[0,np.sin(t),np.cos(t)]]); R=X@Y
    m=np.eye(4); S=np.diag([H/W/r,1/r,-1/r/2]); m[:3,:3]=S@R; m[:3,3]=-(S@R@mid); f.use(); f.clear(.25,.25,.3); ctx.enable(moderngl.DEPTH_TEST); p["m"].write(m.T.astype("f4").tobytes()); p["e"].value=tuple(R[2]); va.render()
    out.paste(Image.frombytes("RGB",(W,H),f.read()).transpose(1),(i%2*W,i//2*H))
out.save(sys.argv[2])
