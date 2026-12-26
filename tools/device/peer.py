"""Another Syncthing, as on someone's computer: shares a folder with the device it is told, and stays until it is ended."""
import json, os, shutil, socket, subprocess, sys, time
R = '/tmp/peer'; shutil.rmtree(R, ignore_errors=True); os.makedirs(R + '/saves'); open(R + '/saves/FromPC.srm', 'w').write('from-pc\n')
def ask(what, method='GET', body=None):
    s = socket.socket(socket.AF_UNIX); s.settimeout(20); s.connect(R + '/api'); b = b'' if body is None else json.dumps(body).encode(); o = b''
    s.sendall(f'{method} /rest/{what} HTTP/1.0\r\nHost: localhost\r\nX-API-Key: peer\r\nContent-Length: {len(b)}\r\n\r\n'.encode() + b)
    while x := s.recv(65536): o += x
    r = o.partition(b'\r\n\r\n')[2]; return json.loads(r) if r[:1] in (b'{', b'[') else r
p = subprocess.Popen(['syncthing', 'serve'], env={**os.environ, 'HOME': R, 'STHOMEDIR': R + '/home', 'STNOUPGRADE': '1', 'STNOBROWSER': '1', 'STNODEFAULTFOLDER': '1', 'STGUIADDRESS': f'unix://{R}/api', 'STGUIAPIKEY': 'peer'}, stdout=open(R + '/log', 'w'), stderr=subprocess.STDOUT)
try:
    for _ in range(100):
        try: ask('noauth/health'); break
        except OSError: time.sleep(.3)
    me = ask('system/status')['myID']; print('The other one is', me, flush=True)
    ask('config/options', 'PATCH', {'listenAddresses': ['tcp://:22099'], 'urAccepted': -1, 'globalAnnounceEnabled': False, 'relaysEnabled': False})
    ask(f'config/devices/{me}', 'PATCH', {'name': 'My PC'})
    ask('config/devices', 'POST', {'deviceID': sys.argv[1], 'name': 'FITA', 'addresses': ['tcp://127.0.0.1:22070']})
    ask('config/folders', 'POST', {'id': 'retroarch-saves', 'label': 'RetroArch/saves', 'path': R + '/saves', 'fsWatcherDelayS': 1, 'devices': [{'deviceID': sys.argv[1]}]})
    p.wait()
finally: p.terminate()
