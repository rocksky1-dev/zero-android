package app.buddy.assistant;

import android.content.Context;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Exposes ALL installed skills (/root/.agents/skills and /root/.config/opencode/skills)
 * to every AI agent in Zero (OpenCode, Own API, NVIDIA NIM, LM Studio, Claude Code, Codex, Copilot, Pi).
 */
final class ZeroSkillsBridge {
    private static volatile long lastScanMs = 0L;
    private static volatile String cachedHeader = "";

    private ZeroSkillsBridge() {
    }

    static void invalidate() {
        lastScanMs = 0L;
    }

    /** Returns a compact prompt header listing every installed SKILL.md with its path and description. */
    static String promptHeader(Context c) {
        if (c == null || !Linux.installed(c)) return "";
        long now = System.currentTimeMillis();
        if (now - lastScanMs < 5000L && !cachedHeader.isEmpty()) return cachedHeader;
        File linuxRoot = Linux.root(c);
        Map<String, String[]> found = new LinkedHashMap<>();
        scanDir(new File(linuxRoot, "root/.agents/skills"), "/root/.agents/skills", found);
        scanDir(new File(linuxRoot, "root/.config/opencode/skills"), "/root/.config/opencode/skills", found);
        if (found.isEmpty()) {
            lastScanMs = now;
            cachedHeader = "";
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("[Installed Skills — Whenever a request matches any skill below, READ its SKILL.md first using your file/shell tool and follow it strictly! All Linux, file, git, GitHub (gh), and phone tools are available:]\n");
        int count = 0;
        for (Map.Entry<String, String[]> e : found.entrySet()) {
            if (count >= 40) {
                sb.append("- (+").append(found.size() - count).append(" more in /root/.agents/skills/)\n");
                break;
            }
            sb.append("- ").append(e.getKey()).append(": `").append(e.getValue()[0]).append("`");
            if (!e.getValue()[1].isEmpty()) sb.append(" — ").append(e.getValue()[1]);
            sb.append("\n");
            count++;
        }
        sb.append("\n");
        cachedHeader = sb.toString();
        lastScanMs = now;
        return cachedHeader;
    }

    private static void scanDir(File dir, String linuxPrefix, Map<String, String[]> out) {
        if (dir == null || !dir.isDirectory()) return;
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File k : kids) {
            if (!k.isDirectory()) continue;
            String name = k.getName();
            if (name.startsWith(".") || out.containsKey(name)) continue;
            File sm = new File(k, "SKILL.md");
            if (!sm.isFile() || sm.length() <= 0) continue;
            out.put(name, new String[]{linuxPrefix + "/" + name + "/SKILL.md", extractDesc(sm)});
        }
    }

    private static String extractDesc(File f) {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            boolean inFm = false;
            String firstBody = "";
            for (int i = 0; i < 40; i++) {
                String line = r.readLine();
                if (line == null) break;
                String t = line.trim();
                if (i == 0 && t.equals("---")) {
                    inFm = true;
                    continue;
                }
                if (inFm) {
                    if (t.equals("---")) {
                        inFm = false;
                        continue;
                    }
                    if (t.toLowerCase().startsWith("description:")) {
                        String d = t.substring("description:".length()).trim();
                        d = d.replaceAll("^['\"]|['\"]$", "");
                        if (!d.isEmpty()) return cap(d, 90);
                    }
                } else if (firstBody.isEmpty() && !t.isEmpty() && !t.startsWith("---")) {
                    firstBody = t.replaceAll("^#+\\s*", "");
                }
            }
            return cap(firstBody, 90);
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String cap(String s, int max) {
        s = s.replace("\n", " ").replace("\r", " ").trim();
        return s.length() > max ? s.substring(0, max - 1) + "…" : s;
    }
}
