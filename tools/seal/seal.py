"""The golden N on boxes of Switch games that run natively. pip install cairocffi"""
import cairocffi as c, math
S=512; s=c.ImageSurface(c.FORMAT_ARGB32,S,S); x=c.Context(s); m=S/2
def star(r,n=22,d=.055):
    x.new_path()
    for i in range(n*24+1):
        a=i/(n*24)*2*math.pi; k=r*(1-d+d*math.cos(a*n)); x.line_to(m+k*math.cos(a),m+k*math.sin(a))
    x.close_path()
def gold(y0,y1,stops):
    g=c.LinearGradient(0,y0,S*.25,y1)
    for p,h in stops: g.add_color_stop_rgb(p,*(int(h[i:i+2],16)/255 for i in (0,2,4)))
    return g
for i in range(10):
    x.save(); x.translate(0,9); star(238+i*1.6); x.set_source_rgba(0,0,0,.05); x.fill(); x.restore()
star(236); x.set_source(gold(20,490,[(0,'FFF3B0'),(.3,'F2C13C'),(.55,'C98A12'),(.75,'F7D560'),(1,'A66A08')])); x.fill_preserve(); x.set_source_rgb(.36,.21,.02); x.set_line_width(6); x.stroke()
x.arc(m,m,186,0,7); x.set_source(gold(70,440,[(0,'B87A0E'),(.5,'F9DC72'),(1,'FFF1B4')])); x.fill()
x.arc(m,m,174,0,7); x.set_source(gold(80,430,[(0,'FFE58A'),(.45,'EDB52E'),(1,'B9780D')])); x.fill()
def n():
    x.new_path(); h=104; w=92; t=46
    for a,b in [(-w,h),(-w,-h),(-w+t+6,-h),(w-t,h*.30),(w-t,-h),(w,-h),(w,h),(w-t-6,h),(-w+t,-h*.30),(-w+t,h)]: x.line_to(m+a,m+b)
    x.close_path()
x.set_line_join(c.LINE_JOIN_ROUND)
x.save(); x.translate(0,6); n(); x.set_source_rgba(.3,.16,0,.55); x.set_line_width(16); x.stroke_preserve(); x.fill(); x.restore()
n(); x.set_source_rgb(.36,.21,.02); x.set_line_width(16); x.stroke_preserve(); x.set_source(gold(150,360,[(0,'FFFFFF'),(1,'FFF0B8')])); x.fill()
x.save(); star(232); x.clip(); x.rotate(-.5); x.rectangle(-60,250,900,46); x.rectangle(-60,312,900,16); x.set_source_rgba(1,1,1,.20); x.fill(); x.restore()
s.write_to_png('/tmp/seal.png')
from PIL import Image
Image.open('/tmp/seal.png').save('app/src/main/res/drawable-nodpi/native_seal.webp',quality=92)
