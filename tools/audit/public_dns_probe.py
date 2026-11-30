#!/usr/bin/env python3
"""Fail closed if DNS/53 is intercepted or public root access is unavailable."""
import json, socket, struct
from pathlib import Path

def query(host, tcp, name='.'):
    labels=b''.join(bytes([len(p)])+p.encode() for p in name.rstrip('.').split('.') if p)+b'\0'
    q=struct.pack('!6H',0x5a31,0,1,0,0,0)+labels+struct.pack('!HH',2 if name=='.' else 1,1)
    with socket.socket(socket.AF_INET,socket.SOCK_STREAM if tcp else socket.SOCK_DGRAM) as s:
        s.settimeout(3)
        if tcp:
            s.connect((host,53));s.sendall(struct.pack('!H',len(q))+q)
            def read(n):
                b=b''
                while len(b)<n:
                    p=s.recv(n-len(b))
                    if not p:raise EOFError()
                    b+=p
                return b
            wire=read(struct.unpack('!H',read(2))[0])
        else:
            s.connect((host,53));s.send(q);wire=s.recv(8192)
    ident,flags,_,answers,_,_=struct.unpack_from('!6H',wire)
    assert ident==0x5a31
    return {'rcode':flags&15,'authoritative':bool(flags&0x400),'answers':answers,'truncated':bool(flags&0x200)}

result={'negative_control':{},'roots':[]}
for tcp in [False,True]:
    try: result['negative_control']['tcp' if tcp else 'udp']=query('192.0.2.254',tcp,'example.com')
    except (OSError,EOFError) as e:result['negative_control']['tcp' if tcp else 'udp']={'no_reply':True,'error':type(e).__name__}
for ip in ['198.41.0.4','199.9.14.201']:
    for tcp in [False,True]:
        r={'server':ip,'transport':'tcp' if tcp else 'udp'}
        try:r.update(query(ip,tcp))
        except (OSError,EOFError) as e:r['error']=type(e).__name__
        result['roots'].append(r)
result['passed']=all(v.get('no_reply') for v in result['negative_control'].values()) and all(
    any(r['transport']==transport and r.get('authoritative') and r.get('rcode')==0 and r.get('answers',0)>0 for r in result['roots']) for transport in ['udp','tcp'])
Path('build/audit').mkdir(parents=True,exist_ok=True)
Path('build/audit/public-network.json').write_text(json.dumps(result,indent=2)+'\n')
print(json.dumps(result,indent=2));raise SystemExit(0 if result['passed'] else 1)
