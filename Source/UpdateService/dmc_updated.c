// DMC WLAN-Update, Tuersteher.
// Wartet im Heimnetz auf Port 8099 und startet je Verbindung das Pruefprogramm DmcUpdate (Java, dmc_update.jar) mit dem Socket als
// Ein- und Ausgabe. Dieser Teil liest selbst keine Netzwerkdaten. Was nicht mit dem Update-Schluessel des PCs signiert ist, lehnt DmcUpdate ab.
// Immer nur eine Verbindung gleichzeitig, nur aus privaten IPv4-Netzen, abschaltbar in den DMC-Einstellungen (Datei OFF).
#include <arpa/inet.h>
#include <errno.h>
#include <fcntl.h>
#include <signal.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/time.h>
#include <sys/wait.h>
#include <unistd.h>

#define PORT 8099
#define OFF "/data/user_de/0/de.dmc.tvos.launcher/files/wlan_update_off"
#define DIR_ "/product/etc/dmc/"

static int local(uint32_t a) { // Adresse in Host-Reihenfolge
    return a >> 24 == 10 || a >> 20 == (172 << 4 | 1) || a >> 16 == (192 << 8 | 168) || a >> 16 == (169 << 8 | 254) || a >> 24 == 127;
}

static void child(int c) {
    struct timeval t = { 20, 0 };
    setsockopt(c, SOL_SOCKET, SO_RCVTIMEO, &t, sizeof t); setsockopt(c, SOL_SOCKET, SO_SNDTIMEO, &t, sizeof t);
    int n = open("/dev/null", O_RDWR);
    if (n < 0 || dup2(c, 0) < 0 || dup2(c, 1) < 0 || dup2(n, 2) < 0) _exit(1);
    if (n > 2) close(n);
    if (c > 2) close(c);
    setenv("CLASSPATH", DIR_ "dmc_update.jar", 1);
    execl("/system/bin/app_process", "app_process", "/system/bin", "de.dmc.update.DmcUpdate", DIR_ "update_key.pub", (char *)NULL);
    _exit(1);
}

int main(void) {
    int one = 1, s = socket(AF_INET, SOCK_STREAM | SOCK_CLOEXEC, 0);
    struct sockaddr_in a;
    memset(&a, 0, sizeof a);
    a.sin_family = AF_INET; a.sin_port = htons(PORT);
    signal(SIGPIPE, SIG_IGN);
    if (s < 0 || setsockopt(s, SOL_SOCKET, SO_REUSEADDR, &one, sizeof one) || bind(s, (struct sockaddr *)&a, sizeof a) || listen(s, 4)) { perror("socket"); return 1; }
    for (;;) {
        socklen_t n = sizeof a;
        int c = accept4(s, (struct sockaddr *)&a, &n, SOCK_CLOEXEC);
        if (c < 0) { if (errno != EINTR) sleep(1); continue; }
        if (!local(ntohl(a.sin_addr.s_addr)) || !access(OFF, F_OK)) { close(c); continue; }
        pid_t p = fork();
        if (p == 0) child(c);
        close(c);
        int st = 1;
        if (p > 0) while (waitpid(p, &st, 0) < 0 && errno == EINTR) {}
        if (st) sleep(1); // bremst Fehlversuche
    }
}
