package com.luacore.runtime.docs;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Generates a zero-dependency, searchable single-file HTML reference tailored to the live modpack
 * (built-in equivalent of kubejs-offline-documentation, powered by the exact same DocModel IR).
 */
public final class OfflineHtmlDocGenerator {
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private OfflineHtmlDocGenerator() {}

    public static Path generate(DocModel model, Path outputHtmlFile) throws IOException {
        Files.createDirectories(outputHtmlFile.toAbsolutePath().getParent());
        String json = GSON.toJson(model).replace("</script>", "<\\/script>");
        String html = """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="UTF-8" />
                  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                  <title>LuaCore — Live Modpack Reference</title>
                  <style>
                    :root { color-scheme: dark; --bg: #0f1117; --card: #171a23; --border: #272c3d; --accent: #6aa8ff; --text: #e6ebf5; --muted: #93a1be; }
                    body { margin: 0; font-family: system-ui, -apple-system, sans-serif; background: var(--bg); color: var(--text); }
                    header { position: sticky; top: 0; background: #131620; border-bottom: 1px solid var(--border); padding: 14px 24px; display: flex; gap: 16px; align-items: center; }
                    h1 { margin: 0; font-size: 18px; color: var(--accent); }
                    input { flex: 1; max-width: 520px; background: var(--bg); color: var(--text); border: 1px solid var(--border); border-radius: 8px; padding: 8px 12px; font-size: 14px; }
                    main { max-width: 1120px; margin: 24px auto; padding: 0 20px 64px; display: grid; gap: 16px; }
                    .card { background: var(--card); border: 1px solid var(--border); border-radius: 10px; padding: 16px 20px; }
                    .badge { display: inline-block; font-size: 11px; padding: 2px 8px; border-radius: 999px; background: #222a40; color: var(--accent); margin-right: 6px; }
                    code { font-family: ui-monospace, SFMono-Regular, Consolas, monospace; color: #b7d7ff; }
                    .muted { color: var(--muted); font-size: 13px; }
                  </style>
                </head>
                <body>
                  <header>
                    <h1>LuaCore Live Modpack Docs</h1>
                    <input id="q" type="search" placeholder="Search classes, methods, events, registries..." autofocus />
                  </header>
                  <main id="out"></main>
                  <script>
                    const DATA = __LUACORE_DATA__;
                    const out = document.getElementById('out');
                    const input = document.getElementById('q');
                    function render(query) {
                      const q = (query || '').trim().toLowerCase();
                      out.innerHTML = '';
                      for (const ev of DATA.events || []) {
                        if (q && !(ev.id + ' ' + ev.description + ' ' + ev.side).toLowerCase().includes(q)) continue;
                        const div = document.createElement('div');
                        div.className = 'card';
                        div.innerHTML = `<span class="badge">EVENT</span><span class="badge">${ev.side}</span>${ev.cancellable ? '<span class="badge">cancellable</span>' : ''}<code>${ev.id}</code><p class="muted">${ev.description || ''}</p>`;
                        out.appendChild(div);
                      }
                      for (const cls of DATA.classes || []) {
                        const hay = (cls.name + ' ' + cls.description + ' ' + (cls.methods || []).map(m => m.name).join(' ')).toLowerCase();
                        if (q && !hay.includes(q)) continue;
                        const div = document.createElement('div');
                        div.className = 'card';
                        const methods = (cls.methods || []).map(m => `<li><code>${cls.name}${m.isMethod ? ':' : '.'}${m.name}(${(m.params||[]).map(p => p.name + ': ' + p.type).join(', ')}) -> ${m.returnType || 'nil'}</code> <span class="muted">${m.description || ''}</span></li>`).join('');
                        div.innerHTML = `<span class="badge">CLASS</span><strong>${cls.name}</strong><p class="muted">${cls.description || ''}</p><ul>${methods}</ul>`;
                        out.appendChild(div);
                      }
                    }
                    input.addEventListener('input', e => render(e.target.value));
                    render('');
                  </script>
                </body>
                </html>
                """.replace("__LUACORE_DATA__", json);
        Files.writeString(outputHtmlFile, html, StandardCharsets.UTF_8);
        return outputHtmlFile;
    }
}
