// ตรวจทางคุยสด (Gemini Live ผ่านตัวกลางสบายใจ v0.6) ด้วยของจริง — รันบน GitHub Actions: node live_check.mjs
// 1) หาว่ารุ่นไหนใช้ได้กับกุญแจของ Arak  2) ให้ผู้ช่วยพูดประโยคทดสอบเป็นเสียงไทย (ได้ไฟล์เสียงไว้ทดสอบแอป)
// 3) ส่งเสียงนั้นเข้าไปเหมือนพูดใส่ไมค์ → ต้องฟังออก + เรียกเครื่องมือ play_songs  4) ประโยคที่มีช่วงเงียบกลางประโยค ต้องไม่ตัดก่อนจบ
import WebSocket from 'ws';
import fs from 'fs';
const R = process.env.RELAY || 'https://sabaijai.arak-tattoo.workers.dev';
const T = process.env.TOPIC || ('livechk_' + Date.now() + 'x');
const OUT = process.env.OUT || 'out';
fs.mkdirSync(OUT, { recursive: true });
const MODELS = (process.env.MODELS || 'gemini-3.8-live,gemini-3.1-flash-live-preview,gemini-2.5-flash-native-audio-preview-12-2025,gemini-2.5-flash-native-audio-preview-09-2025').split(',');
const log = (...a) => console.log(new Date().toISOString().slice(11, 23), ...a);
const TOOLS = [{ functionDeclarations: [
  { name: 'play_songs', description: 'Play music on the phone. Use songs for specific real songs; or query for one specific song/artist.', parameters: { type: 'OBJECT', properties: { songs: { type: 'ARRAY', items: { type: 'OBJECT', properties: { title: { type: 'STRING' }, artist: { type: 'STRING' } }, required: ['title'] } }, mood: { type: 'STRING' } }, required: ['songs'] } },
  { name: 'end_conversation', description: 'Call when the user is done talking.', parameters: { type: 'OBJECT', properties: {} } },
] }];
function open(model, sys, opts = {}) {
  return new Promise((resolve) => {
    const url = R.replace(/^http/, 'ws') + '/t/' + T + '/live';
    const ws = new WebSocket(url);
    const st = { ws, model, audio: [], inTr: '', outTr: '', calls: [], events: [], done: null, setup: false, err: null, closed: null };
    ws.on('unexpected-response', (q, r) => { let b = ''; r.on('data', d => b += d); r.on('end', () => { st.err = 'http ' + r.statusCode + ' ' + b; resolve(st); }); });
    ws.on('error', (e) => { st.err = String(e); resolve(st); });
    ws.on('close', (c, why) => { st.closed = c + ' ' + String(why).slice(0, 300); if (!st.setup) resolve(st); });
    ws.on('open', () => {
      const setup = { model: 'models/' + model, generationConfig: { responseModalities: ['AUDIO'], speechConfig: { voiceConfig: { prebuiltVoiceConfig: { voiceName: 'Charon' } } } },
        systemInstruction: { parts: [{ text: sys }] }, inputAudioTranscription: {}, outputAudioTranscription: {},
        realtimeInputConfig: { automaticActivityDetection: { silenceDurationMs: 1200, prefixPaddingMs: 200, endOfSpeechSensitivity: 'END_SENSITIVITY_LOW' } }, ...(opts.extra || {}) };
      if (opts.tools !== false) setup.tools = TOOLS;
      ws.send(JSON.stringify({ setup }));
    });
    ws.on('message', (m) => {
      let j; try { j = JSON.parse(String(m)); } catch (e) { return; }
      if (j.setupComplete) { st.setup = true; resolve(st); return; }
      const sc = j.serverContent;
      if (sc) {
        for (const p of sc.modelTurn?.parts || []) if (p.inlineData?.data) st.audio.push(Buffer.from(p.inlineData.data, 'base64'));
        if (sc.inputTranscription?.text) st.inTr += sc.inputTranscription.text;
        if (sc.outputTranscription?.text) st.outTr += sc.outputTranscription.text;
        if (sc.interrupted) st.events.push('interrupted');
        if (sc.turnComplete) { st.events.push('turnComplete'); st.done && st.done(); }
      }
      if (j.toolCall) { st.calls.push(...j.toolCall.functionCalls); st.events.push('toolCall'); st.done && st.done(); }
      if (j.goAway) st.events.push('goAway');
    });
  });
}
const wait = (st, ms) => new Promise((r) => { const t = setTimeout(r, ms); st.done = () => { clearTimeout(t); setTimeout(r, 300); }; });
const sendText = (st, text, how) => st.ws.send(JSON.stringify(how === 'client' ? { clientContent: { turns: [{ role: 'user', parts: [{ text }] }], turnComplete: true } } : { realtimeInput: { text } }));
function down(pcm24) { // 24k → 16k (เอา 2 จาก 3)
  const n = Math.floor(pcm24.length / 2), out = Buffer.alloc(Math.floor(n * 2 / 3) * 2);
  for (let i = 0, o = 0; o < out.length; i += 1.5, o += 2) out.writeInt16LE(pcm24.readInt16LE(Math.floor(i) * 2), o);
  return out;
}
async function streamAudio(st, pcm16k, silenceSec = 2.5) {
  const chunk = 1280; // 40 ms
  const all = Buffer.concat([Buffer.alloc(chunk * 5), pcm16k, Buffer.alloc(Math.round(silenceSec * 32000))]);
  for (let i = 0; i < all.length; i += chunk) {
    st.ws.send(JSON.stringify({ realtimeInput: { audio: { data: all.subarray(i, i + chunk).toString('base64'), mimeType: 'audio/pcm;rate=16000' } } }));
    await new Promise((r) => setTimeout(r, 40));
  }
}
const result = { relay: R, topic: T, models: {}, ok: false };
await fetch(R + '/t/' + T + '/pub', { method: 'POST', body: 'live check start' });
log('health', await (await fetch(R + '/health')).text());
let good = null, how = 'realtime';
for (const m of MODELS) {
  const st = await open(m, 'You are a Thai voice assistant. Answer in Thai, very short.');
  if (!st.setup) { result.models[m] = 'no: ' + (st.err || st.closed); log('model', m, result.models[m]); continue; }
  for (const h of ['realtime', 'client']) {
    sendText(st, 'สวัสดีครับ ตอบสั้นๆ', h); await wait(st, 15000);
    if (st.audio.length) { how = h; break; }
  }
  result.models[m] = st.audio.length ? `ok audio=${st.audio.reduce((a, b) => a + b.length, 0)}B text=${how} out="${st.outTr.slice(0, 80)}"` : 'setup ok but no audio ' + st.events.join(',') + ' ' + (st.closed || '');
  log('model', m, result.models[m]); st.ws.close();
  if (st.audio.length) { good = m; break; }
}
result.model = good; result.textVia = how;
if (good) {
  // 2) ทำเสียงไทยทดสอบ (ผู้ช่วยอ่านตามประโยค)
  const say = async (line) => { const st = await open(good, 'You are a text-to-speech reader. Read the user\'s Thai text aloud exactly, word for word, naturally, nothing else.', { tools: false }); sendText(st, line, how); await wait(st, 20000); st.ws.close(); return Buffer.concat(st.audio); };
  // บางครั้งเสียงที่ได้ขาดเหลือแค่คำแรก → ทำใหม่จนยาวพอ (ประโยคนี้ ~3 วิ)
  const sayFull = async (line, sec) => { let best = Buffer.alloc(0); for (let i = 0; i < 5; i++) { const a = await say(line); if (a.length > best.length) best = a; if (best.length >= sec * 48000) break; log('tts too short', a.length, line); } return best; };
  const a1 = await sayFull('สบายใจ เปิดเพลงคิดถึง ของบอดี้สแลมหน่อย', 2.2);
  const p1 = down(a1); fs.writeFileSync(OUT + '/say_play_16k.pcm', p1); log('tts1', a1.length, '→16k', p1.length);
  const a2 = await sayFull('ขอเพลง', 0.4); const a3 = await sayFull('แนวชิลๆ ฟังสบายๆ ตอนขับรถ', 1.6);
  // ตัดความเงียบหัวท้ายก่อนต่อกัน → ช่วงเว้นกลางประโยคเป็น 0.9 วิจริง (เดิมบางครั้งรวมเกิน 1.8 วิ แอปเลยถือว่าพูดจบ ชุดทดสอบตกทั้งที่แอปถูก)
  const trim = (b) => { const n = b.length >> 1, f = 480; let s = 0, e = n; const loud = (i) => { let m = 0; for (let k = i; k < Math.min(n, i + f); k++) m = Math.max(m, Math.abs(b.readInt16LE(k * 2))); return m > 500; }; while (s < n && !loud(s)) s += f; while (e > s && !loud(Math.max(0, e - f))) e -= f; return Buffer.from(b.subarray(Math.max(0, s - f) * 2, Math.min(n, e + f) * 2)); };
  const p2 = Buffer.concat([trim(down(a2)), Buffer.alloc(32000 * 0.9), trim(down(a3))]); fs.writeFileSync(OUT + '/say_pause_16k.pcm', p2); log('tts2 with 0.9s pause', p2.length);
  if (process.env.ONLY_TTS) { log('ONLY_TTS done'); process.exit(0); }
  // 2b) v2.49: ส่งเสียงที่อัดเอง (WAV) ให้ผู้ช่วย /ai → ต้องได้ยินครบ (รวมคำก่อนช่วงเงียบ)
  const wav = (pcm) => { const h = Buffer.alloc(44); h.write('RIFF', 0); h.writeUInt32LE(36 + pcm.length, 4); h.write('WAVE', 8); h.write('fmt ', 12); h.writeUInt32LE(16, 16); h.writeUInt16LE(1, 20); h.writeUInt16LE(1, 22); h.writeUInt32LE(16000, 24); h.writeUInt32LE(32000, 28); h.writeUInt16LE(2, 32); h.writeUInt16LE(16, 34); h.write('data', 36); h.writeUInt32LE(pcm.length, 40); return Buffer.concat([h, pcm]); };
  result.audioAi = [];
  const p2short = Buffer.concat([down(a2), Buffer.alloc(32000 * 0.3), down(a3)]);   // แบบที่แอป v2.49 ส่ง (ย่อช่วงเงียบเหลือ 0.3 วิ)
  for (const [name, pcm] of [['play', p1], ['pause', p2], ['pause_short', p2short]]) {
    const t0 = Date.now();
    const r = await fetch(R + '/t/' + T + '/ai', { method: 'POST', body: JSON.stringify({ audio: wav(pcm).toString('base64'), lang: 'th' }) });
    const j = await r.text(); result.audioAi.push({ name, ms: Date.now() - t0, reply: j });
    log('audio ai', name, (Date.now() - t0) + 'ms', j);
  }
  if (process.env.ONLY_AUDIO) { fs.writeFileSync(OUT + '/live_check.json', JSON.stringify(result, null, 1)); process.exit(0); }
  // 3) ส่งเสียงเหมือนพูดใส่ไมค์
  const SYS = 'You are Sabaijai, a Thai in-car voice assistant. Speak Thai, short. When the user asks for a song, call play_songs with real songs.';
  let st = await open(good, SYS); await streamAudio(st, p1); await wait(st, 20000);
  result.audioIn = { heard: st.inTr, calls: st.calls.map((c) => c.name + ' ' + JSON.stringify(c.args)), events: st.events };
  log('audio in', JSON.stringify(result.audioIn));
  if (st.calls[0]) { st.ws.send(JSON.stringify({ toolResponse: { functionResponses: [{ id: st.calls[0].id, name: st.calls[0].name, response: { result: 'playing คิดถึง - Bodyslam' } }] } })); st.done = null; st.audio = []; st.outTr = ''; await wait(st, 15000); result.afterTool = { said: st.outTr, audio: st.audio.length }; log('after tool', JSON.stringify(result.afterTool)); }
  st.ws.close();
  // 4) เว้นจังหวะ 0.9 วิกลางประโยค
  st = await open(good, SYS); await streamAudio(st, p2); await wait(st, 20000);
  result.pause = { heard: st.inTr, calls: st.calls.map((c) => c.name + ' ' + JSON.stringify(c.args)), said: st.outTr.slice(0, 200), events: st.events };
  log('pause', JSON.stringify(result.pause)); st.ws.close();
  result.ok = result.audioIn.calls.length > 0;
}
fs.writeFileSync(OUT + '/live_check.json', JSON.stringify(result, null, 1));
log('RESULT', JSON.stringify(result));
process.exit(0);
