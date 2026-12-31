// DMC GameMapper Touch-Dienst.
// Legt einen virtuellen Touchscreen an (Linux uinput) und bewegt dessen Finger auf Anweisung des DMC-Launchers.
// Auf Wunsch legt er die virtuelle Maus des Joy-Con-Dienstes still (EVIOCGRAB). Ihre Ereignisse verwirft er ungelesen.
// Andere Eingabegeraete oeffnet er nur kurz, um den Namen zu lesen. Er kennt keine Apps und nimmt nur Verbindungen des Launchers an (Pruefung der Benutzer-ID).
// Bricht die Verbindung ab, werden alle Finger sofort losgelassen.
//
// Protokoll (SOCK_SEQPACKET, abstrakter Name "dmc_gamemapper", Little Endian):
//   Launcher -> Dienst  'F' n  n * { u8 finger, u8 beruehrt, u16 x, u16 y }   ein Paket = ein gemeinsames Touch-Ereignis
//   Launcher -> Dienst  'M' 1|0                                            virtuelle Maus stilllegen oder freigeben
//   Launcher -> Dienst  'H'                                                  Antwort: 'H' version finger
#include <errno.h>
#include <fcntl.h>
#include <linux/uinput.h>
#include <poll.h>
#include <signal.h>
#include <stddef.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/system_properties.h>
#include <sys/un.h>
#include <unistd.h>

#define VERSION 3
#define MOUSE "Joycond Virtual Mouse"
#define FINGERS 10
#define RANGE 32767
#define OWNER "/data/user/0/de.dmc.tvos.launcher"

static int ui = -1;
static int down[FINGERS], px[FINGERS], py[FINGERS];
static int next_id = 1;
static volatile sig_atomic_t quit = 0;
static void stop(int s) { (void)s; quit = 1; }

static struct input_event buf[FINGERS * 4 + 4];
static int count;
static void ev(int type, int code, int value) {
    struct input_event *e = &buf[count++];
    memset(e, 0, sizeof *e);
    e->type = (uint16_t)type; e->code = (uint16_t)code; e->value = value;
}
static int flush_events(void) {
    if (!count) return 0;
    ev(EV_SYN, SYN_REPORT, 0);
    ssize_t n = (ssize_t)(count * sizeof buf[0]);
    count = 0;
    return write(ui, buf, (size_t)n) == n ? 0 : -1;
}

static int any(void) { for (int i = 0; i < FINGERS; i++) if (down[i]) return 1; return 0; }

static void apply(int f, int on, int x, int y) {
    if (f < 0 || f >= FINGERS || (!on && !down[f])) return;
    if (on && down[f] && px[f] == x && py[f] == y) return;
    ev(EV_ABS, ABS_MT_SLOT, f);
    if (!on) { ev(EV_ABS, ABS_MT_TRACKING_ID, -1); down[f] = 0; return; }
    if (!down[f]) { ev(EV_ABS, ABS_MT_TRACKING_ID, next_id); next_id = next_id % 65535 + 1; down[f] = 1; }
    ev(EV_ABS, ABS_MT_POSITION_X, px[f] = x); ev(EV_ABS, ABS_MT_POSITION_Y, py[f] = y);
}

static int commit(int before) {
    if (!count) return 0;
    int now = any();
    if (now != before) ev(EV_KEY, BTN_TOUCH, now);
    return flush_events();
}

static void release_all(void) { int b = any(); for (int i = 0; i < FINGERS; i++) apply(i, 0, 0, 0); commit(b); }

static int axis(int code, int max) {
    struct uinput_abs_setup a;
    memset(&a, 0, sizeof a);
    a.code = (uint16_t)code; a.absinfo.maximum = max;
    return ioctl(ui, UI_SET_ABSBIT, code) || ioctl(ui, UI_ABS_SETUP, &a);
}

static int create_device(void) {
    struct uinput_setup s;
    ui = open("/dev/uinput", O_WRONLY | O_CLOEXEC);
    if (ui < 0) return -1;
    memset(&s, 0, sizeof s);
    s.id.bustype = BUS_VIRTUAL; s.id.vendor = 0x444d; s.id.product = 0x4347; s.id.version = VERSION;
    strcpy(s.name, "DMC GameMapper Touch"); // passende Datei: DMC_GameMapper_Touch.idc
    if (ioctl(ui, UI_SET_EVBIT, EV_KEY) || ioctl(ui, UI_SET_EVBIT, EV_ABS) || ioctl(ui, UI_SET_KEYBIT, BTN_TOUCH) || ioctl(ui, UI_SET_PROPBIT, INPUT_PROP_DIRECT)) return -1;
    if (axis(ABS_MT_SLOT, FINGERS - 1) || axis(ABS_MT_TRACKING_ID, 65535) || axis(ABS_MT_POSITION_X, RANGE) || axis(ABS_MT_POSITION_Y, RANGE)) return -1;
    return ioctl(ui, UI_DEV_SETUP, &s) || ioctl(ui, UI_DEV_CREATE) ? -1 : 0;
}

static int allowed(int c) {
    struct ucred u; socklen_t n = sizeof u; struct stat st;
    return !getsockopt(c, SOL_SOCKET, SO_PEERCRED, &u, &n) && !stat(OWNER, &st) && st.st_uid >= 10000 && u.uid == st.st_uid;
}

// Im Mausmodus schickt der Joy-Con-Dienst rechten Stick und ZR nur an seine Maus, nicht an den Controller. Er liest den Schalter
// laufend, deshalb wirkt er sofort. RESTORE merkt sich, dass der Modus vorher an war, auch ueber einen Stromausfall hinweg.
#define RSMOUSE "persist.vendor.joycond.rsmouse"
#define RESTORE "persist.vendor.dmc.rsmouse"
static int prop_is(const char *name, const char *want) { char v[PROP_VALUE_MAX] = ""; __system_property_get(name, v); return !strcmp(v, want); }
static void rsmouse_off(void) {
    if (prop_is(RSMOUSE, "0") || prop_is(RSMOUSE, "false")) return;
    __system_property_set(RESTORE, "1"); __system_property_set(RSMOUSE, "0");
}
static void rsmouse_back(void) { if (prop_is(RESTORE, "1")) { __system_property_set(RSMOUSE, "1"); __system_property_set(RESTORE, "0"); } }

static int mouse = -1;
static void mouse_close(void) { if (mouse >= 0) close(mouse); mouse = -1; } // Schliessen gibt die Maus frei
static void mouse_free(void) { mouse_close(); rsmouse_back(); }
static void mouse_grab(void) {
    char path[32], name[64];
    mouse_close(); rsmouse_off();
    for (int i = 0; i < 64; i++) {
        snprintf(path, sizeof path, "/dev/input/event%d", i);
        int f = open(path, O_RDONLY | O_NONBLOCK | O_CLOEXEC);
        if (f < 0) continue;
        memset(name, 0, sizeof name);
        if (ioctl(f, EVIOCGNAME(sizeof name - 1), name) > 0 && !strcmp(name, MOUSE) && !ioctl(f, EVIOCGRAB, 1)) { mouse = f; return; }
        close(f);
    }
}

static int listen_socket(void) {
    static const char name[] = "dmc_gamemapper";
    struct sockaddr_un a;
    int s = socket(AF_UNIX, SOCK_SEQPACKET | SOCK_CLOEXEC, 0);
    memset(&a, 0, sizeof a);
    a.sun_family = AF_UNIX; memcpy(a.sun_path + 1, name, sizeof name - 1);
    if (s < 0 || bind(s, (struct sockaddr *)&a, (socklen_t)(offsetof(struct sockaddr_un, sun_path) + sizeof name)) || listen(s, 2)) return -1;
    return s;
}

static int handle(int c) {
    uint8_t b[2 + FINGERS * 6];
    ssize_t n = recv(c, b, sizeof b, 0);
    if (n < 0 && errno == EINTR) return 0;
    if (n <= 0) return -1;
    if (b[0] == 'H') { uint8_t r[3] = { 'H', VERSION, FINGERS }; return send(c, r, sizeof r, MSG_NOSIGNAL) == sizeof r ? 0 : -1; }
    if (b[0] == 'M' && n == 2) { if (b[1]) mouse_grab(); else mouse_free(); return 0; }
    if (b[0] != 'F' || n < 2 || b[1] > FINGERS || n != 2 + b[1] * 6) return -1;
    int before = any();
    for (int i = 0; i < b[1]; i++) {
        const uint8_t *p = b + 2 + i * 6;
        int x = p[2] | p[3] << 8, y = p[4] | p[5] << 8;
        apply(p[0], p[1] != 0, x > RANGE ? RANGE : x, y > RANGE ? RANGE : y);
    }
    return commit(before);
}

int main(void) {
    struct sigaction sa;
    memset(&sa, 0, sizeof sa);
    sa.sa_handler = stop; sigaction(SIGTERM, &sa, NULL); sigaction(SIGINT, &sa, NULL);
    int s = listen_socket();
    if (s < 0) { perror("socket"); return 1; }
    if (create_device()) { perror("uinput"); return 1; }
    rsmouse_back();
    int c = -1;
    while (!quit) {
        // poll uebergeht Eintraege mit negativem Dateideskriptor.
        struct pollfd p[3] = { { s, POLLIN, 0 }, { c, POLLIN, 0 }, { mouse, POLLIN, 0 } };
        if (poll(p, 3, -1) < 0) { if (errno == EINTR) continue; break; }
        if (mouse >= 0 && p[2].revents) { char drop[512]; ssize_t n = read(mouse, drop, sizeof drop); if (n == 0 || (n < 0 && errno != EAGAIN && errno != EINTR)) mouse_close(); }
        if (c >= 0 && p[1].revents && handle(c)) { release_all(); mouse_free(); close(c); c = -1; }
        if (p[0].revents & POLLIN) {
            int n = accept4(s, NULL, NULL, SOCK_CLOEXEC);
            if (n >= 0 && !allowed(n)) close(n);
            // Eine neue Verbindung des Launchers ersetzt die alte, etwa nach dessen Neustart.
            else if (n >= 0) { if (c >= 0) { release_all(); mouse_free(); close(c); } c = n; }
        }
    }
    release_all(); mouse_free();
    ioctl(ui, UI_DEV_DESTROY);
    return 0;
}
