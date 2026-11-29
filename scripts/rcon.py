# RCON_PORT=25597 RCON_PASSWORD=clave python rcon.py "orden 1" "orden 2"
import os, socket, struct, sys
s = socket.create_connection(('127.0.0.1', int(os.environ.get('RCON_PORT', 25575))), 10)


def send(i, t, b):
    p = struct.pack('<ii', i, t) + b.encode() + b'\0\0'
    s.sendall(struct.pack('<i', len(p)) + p)
    n = struct.unpack('<i', s.recv(4))[0]
    d = b''
    while len(d) < n:
        d += s.recv(n - len(d))
    return d[8:-2].decode('utf-8', 'replace')


send(1, 3, os.environ['RCON_PASSWORD'])
for c in sys.argv[1:]:
    print('>', c, '=>', send(2, 2, c)[:400])
