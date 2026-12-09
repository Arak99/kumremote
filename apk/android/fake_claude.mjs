// claude.ai จำลอง (ชุดทดสอบ "จอใช้ Claude"): หน้า /login ตั้งคุกกี้ sessionKey เอง · /api/organizations · /api/organizations/<id>/usage
// node fake_claude.mjs <วินาที>
import http from "http";
const secs = +(process.argv[2] || 1500);
const iso = (ms) => new Date(Date.now() + ms).toISOString();
const srv = http.createServer((q, r) => {
  const ck = q.headers.cookie || "";
  const send = (code, body, type = "application/json") => { r.writeHead(code, { "content-type": type }); r.end(typeof body === "string" ? body : JSON.stringify(body)); };
  console.log(q.method, q.url, "cookie:", ck.includes("sessionKey=") ? "yes" : "no", "ua:", (q.headers["user-agent"] || "").slice(0, 40));
  if (q.url.startsWith("/login")) return send(200, `<html><body style="font:20px sans-serif;padding:30px"><h2>claude.ai (จำลอง)</h2><p>กำลังล็อกอิน…</p><script>setTimeout(()=>{document.cookie="sessionKey=sk-ant-test123; path=/";document.body.innerHTML+="<p>ล็อกอินแล้ว</p>"},1500)</script></body></html>`, "text/html");
  if (!ck.includes("sessionKey=sk-ant-test123")) return send(401, { type: "error", error: { type: "permission_error", message: "Invalid authorization" } });
  if (q.url === "/api/organizations") return send(200, [{ uuid: "org-api", capabilities: ["api"] }, { uuid: "org-chat", capabilities: ["chat", "claude_max"] }]);
  if (q.url === "/api/organizations/org-chat/usage") return send(200, { five_hour: { utilization: 23.4, resets_at: iso(2 * 3600e3 + 14 * 60e3) }, seven_day: { utilization: 91.0, resets_at: iso(3 * 86400e3) }, seven_day_opus: null, extra_usage: { is_enabled: false } });
  send(404, { error: "not_found" });
});
srv.listen(8899, () => console.log("fake claude on 8899"));
setTimeout(() => process.exit(0), secs * 1000);
