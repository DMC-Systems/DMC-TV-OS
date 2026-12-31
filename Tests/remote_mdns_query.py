"""Fragt im Heimnetz per mDNS nach dmctv.local. Aufruf: python Tests/remote_mdns_query.py [eigene IPv4-Adresse]"""
import socket, sys
q = b"\0\1\0\0\0\1\0\0\0\0\0\0\5dmctv\5local\0\0\1\0\1"
s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM); s.settimeout(3)
if len(sys.argv) > 1: s.setsockopt(socket.IPPROTO_IP, socket.IP_MULTICAST_IF, socket.inet_aton(sys.argv[1]))
s.sendto(q, ("224.0.0.251", 5353))
try: d, a = s.recvfrom(1500); print("dmctv.local =", ".".join(map(str, d[-4:])), "von", a[0])
except TimeoutError: print("keine Antwort"); sys.exit(1)
