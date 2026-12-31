package de.dmc.update;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import org.json.*;

/**
 * DMC WLAN-Update, Pruefprogramm. Wird von dmc_updated je Verbindung gestartet, Ein- und Ausgabe sind der Socket.
 * Ablauf: 1. Dienst sendet eine Zufallszahl. 2. PC sendet Auftrag (JSON) und Signatur ueber Zufallszahl und Auftrag.
 * 3. Erst nach gueltiger Signatur nimmt der Dienst Dateien an, prueft deren SHA-256 aus dem Auftrag und fuehrt das Skript des Auftrags aus.
 */
public final class DmcUpdate {
    static final String PROTO = "DMC-UPDATE 1";
    static final File DIR = new File("/data/local/tmp/dmc_update");
    static final long MAX = 1L << 30;
    static volatile boolean trusted;

    static void say(OutputStream o, String s) throws IOException { o.write((s + "\n").getBytes(StandardCharsets.UTF_8)); o.flush(); }

    static byte[] block(DataInputStream in, int max) throws IOException {
        int n = in.readInt();
        if (n <= 0 || n > max) throw new IOException("Laenge");
        byte[] b = new byte[n]; in.readFully(b); return b;
    }

    static boolean verify(byte[] pub, byte[] nonce, byte[] job, byte[] sig) throws Exception {
        Signature s = Signature.getInstance("SHA256withECDSA");
        s.initVerify(KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(Base64.getMimeDecoder().decode(pub))));
        s.update(PROTO.getBytes(StandardCharsets.UTF_8)); s.update(nonce); s.update(job);
        return s.verify(sig);
    }

    static String hex(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format("%02x", x)); return s.toString(); }

    static void wipe() { File[] l = DIR.listFiles(); if (l != null) for (File f : l) if (!f.getName().equals("last.log")) f.delete(); }

    public static void main(String[] a) {
        int code = 1;
        try { code = serve(a[0]); } catch (Throwable t) { if (trusted) try { say(new FileOutputStream(FileDescriptor.out), "END 97 " + t); } catch (IOException e) { /* PC ist weg */ } }
        wipe();
        Runtime.getRuntime().halt(code);
    }

    static int serve(String key) throws Exception {
        DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(FileDescriptor.in), 1 << 16));
        OutputStream out = new FileOutputStream(FileDescriptor.out);
        Thread guard = new Thread(() -> { try { Thread.sleep(15000); } catch (InterruptedException e) { return; } if (!trusted) Runtime.getRuntime().halt(1); });
        guard.setDaemon(true); guard.start();

        byte[] nonce = new byte[32]; new SecureRandom().nextBytes(nonce);
        say(out, PROTO + " " + hex(nonce));
        byte[] job = block(in, 1 << 19), sig = block(in, 512);
        if (!verify(Files.readAllBytes(new File(key).toPath()), nonce, job, sig)) { say(out, "DENIED"); return 1; }
        trusted = true;

        JSONObject o = new JSONObject(new String(job, StandardCharsets.UTF_8));
        JSONArray files = o.getJSONArray("files");
        DIR.mkdirs(); android.system.Os.chmod(DIR.getPath(), 0700); wipe();
        long total = 0;
        for (int i = 0; i < files.length(); i++) {
            long n = files.getJSONObject(i).getLong("size");
            if (n < 0 || n > MAX || (total += n) > MAX) throw new IOException("Update ist zu gross");
        }
        if (DIR.getUsableSpace() < total * 2 + (200L << 20)) throw new IOException("Zu wenig freier Speicher auf der Switch");
        say(out, "OK");

        byte[] buf = new byte[1 << 16];
        for (int i = 0; i < files.length(); i++) {
            JSONObject f = files.getJSONObject(i); MessageDigest md = MessageDigest.getInstance("SHA-256");
            // Feste Namen f0, f1, ...: Pfade aus dem Auftrag landen nie im Dateisystem.
            try (OutputStream w = new FileOutputStream(new File(DIR, "f" + i))) {
                for (long left = f.getLong("size"); left > 0; ) {
                    int n = in.read(buf, 0, (int) Math.min(buf.length, left));
                    if (n < 0) throw new EOFException("Uebertragung abgebrochen");
                    w.write(buf, 0, n); md.update(buf, 0, n); left -= n;
                }
            }
            if (!hex(md.digest()).equals(f.getString("sha256"))) throw new IOException("Datei beschaedigt uebertragen: " + f.optString("name"));
        }

        Process p = new ProcessBuilder("/system/bin/sh", "-c", o.getString("script")).directory(DIR).redirectErrorStream(true).redirectInput(new File("/dev/null")).start();
        boolean online = true, record = o.optBoolean("log");
        try (OutputStream log = record ? new FileOutputStream(new File(DIR, "last.log")) : null;
             BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            // Reisst das WLAN jetzt ab, laeuft das Update trotzdem zu Ende. Das Ergebnis steht dann in last.log.
            for (String l; (l = r.readLine()) != null; ) {
                if (log != null) say(log, l);
                if (online) try { say(out, "| " + l); } catch (IOException e) { online = false; }
            }
            int c = p.waitFor();
            if (log != null) say(log, "END " + c);
            if (online) try { say(out, "END " + c); } catch (IOException e) { /* PC ist weg */ }
            if (c == 0 && o.optBoolean("reboot")) new ProcessBuilder("/system/bin/svc", "power", "reboot").start().waitFor();
        }
        return 0;
    }
}
