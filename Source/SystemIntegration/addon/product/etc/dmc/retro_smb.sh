#!/system/bin/sh
# Leitet Port 445 auf 4450 um (RetroDMC). Wartet, bis das Netzwerk von Android bereit ist, und legt die Regeln nur einmal an.
i=0
while [ "$(getprop init.svc.netd)" != running ] && [ $i -lt 60 ]; do sleep 1; i=$((i + 1)); done
sleep 5
for n in 192.168.0.0/16 10.0.0.0/8 172.16.0.0/12 169.254.0.0/16; do
  iptables -w 10 -t nat -C PREROUTING -s $n -p tcp --dport 445 -j REDIRECT --to-ports 4450 2>/dev/null ||
    iptables -w 10 -t nat -A PREROUTING -s $n -p tcp --dport 445 -j REDIRECT --to-ports 4450 || log -t DMC "RetroDMC: Port 445 nicht umleitbar"
done
