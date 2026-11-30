/*
  KumRemote — สั่งงานด้วยเสียงภาษาไทย (Arak Lab Tools)
  KumVoice.parse(ข้อความ)  → { cmd, value } หรือ null ถ้าไม่เข้าใจ
  KumVoice.listen({ onInterim, onFinal, onError, onEnd })  → เริ่มฟัง (ใช้ระบบฟังเสียงของเบราว์เซอร์ ต้องต่อเน็ต)
  KumVoice.say(ข้อความ)  → ให้มือถือพูดตอบ
  cmd: wake, sleep, shutdown, restart, status, stay, bright (value 10-100), brighter, dimmer, dim (value true/false), help,
       music (value {q, where:'phone'|'pc'|''}), mctl (value next|pause|up|down), pcscr (value off|on|?), shot
  เพิ่มคำใหม่ได้ที่ WORDS ด้านล่าง (คำที่ฟังไม่ออก KumCom จะจดไว้ใน logs\voice_unheard.txt ให้ Claude มาเพิ่ม)
  ประวัติ: 1.0 (26/11/2026) เวอร์ชันแรก
          1.6 (30/11/2026) เพลง: "เปิดเพลง ... (ที่คอม)" · เพลงต่อไป / หยุดเพลง / เสียงดังขึ้น / เบาลง (เล่นที่คอมร้าน)
                           จอคอม: "ปิดจอคอม" / "เปิดจอ" / "จอคอมดับอยู่ไหม" · "ดูหน้าจอคอม" = ขอภาพหน้าจอ
          1.5 (30/11/2026) คำสั่ง รีสตาร์ท (restart / รีบูต / เปิดใหม่) · "อย่ารีสตาร์ท" = ยกเลิกที่ค้าง
          1.4 (28/11/2026) ประโยคปฏิเสธที่ไหนก็ได้ ("ยังไม่ต้องปิดเครื่อง", "อย่าปิดคอม", "อย่าเพิ่งหลับ") = ยกเลิกที่ค้าง ไม่ใช่สั่งปิด/หลับ
                           "ฝันดี ไปนอนแล้ว" (ไม่มีคำว่าคอม) = คุยเล่น ไม่ใช่สั่งคอมหลับ · "ยกเลิก" = ยกเลิกที่ค้าง
          1.3 (26/11/2026) เพิ่มคำคุยจากที่ Arak พูดจริง (voice_unheard): ทดสอบ, วัดดี (= หวัดดี ที่ระบบฟังเพี้ยน), ดีขึ้นแล้ว ฯลฯ
          1.2 (26/11/2026) กดค้างแล้วพูด ปล่อยเมื่อพูดจบ (opts.hold), แจ้งตอนไมค์พร้อมจริง (onReady → สั่นเบาๆ)
          1.1 (26/11/2026) คุยเล่น/ทักทายได้ (cmd 'chat' + คำตอบ), ฟังนานขึ้น: ไม่ได้ยินเสียงจะฟังต่อเองจนครบ ~10 วินาที (เดิมปิดเร็ว)
*/
(function () {
  'use strict';
  var WORDS = {
    stay: ['อยู่ต่อ', 'ไม่ต้องหลับ', 'อย่าเพิ่งหลับ', 'ไม่ต้องนอน', 'ยังไม่ต้องหลับ', 'อย่าหลับ', 'ไม่ต้องsleep', 'stay'],
    restart: ['รีสตาร์ท', 'รีสตาร์ต', 'รีสตาท', 'restart', 'reboot', 'รีบูต', 'รีบูท', 'เปิดใหม่'],
    shutdown: ['ปิดเครื่อง', 'ปิดคอม', 'ชัตดาวน์', 'shutdown', 'shutdown', 'ดับเครื่อง', 'ปิดไปเลย', 'ปิดคอมพิวเตอร์'],
    sleep: ['สลีป', 'sleep', 'หลับ', 'นอน', 'พักเครื่อง', 'พักคอม', 'สลีฟ', 'สรีป'],
    wake: ['ปลุก', 'ตื่น', 'เปิดคอม', 'เปิดเครื่อง', 'wake', 'เปิดหน่อย', 'เปิดคอมพิวเตอร์', 'เปิดที'],
    status: ['สถานะ', 'status', 'เช็คคอม', 'เช็กคอม', 'เช็คหน่อย', 'เช็คสถานะ', 'คอมเป็นไง', 'คอมเป็นยังไง', 'คอมโอเคไหม', 'คอมยังอยู่ไหม'],
    help: ['ช่วยด้วย', 'ทำอะไรได้', 'สั่งอะไรได้', 'มีคำสั่งอะไร', 'help', 'ใช้ยังไง'],
    brighter: ['สว่างขึ้น', 'สว่างกว่านี้', 'เพิ่มแสง', 'เพิ่มความสว่าง', 'จอสว่างหน่อย', 'สว่างหน่อย'],
    dimmer: ['หรี่จอ', 'หรี่ลง', 'มืดลง', 'ลดแสง', 'ลดความสว่าง', 'จอมืดหน่อย', 'หรี่หน่อย']
  };
  // คุยเล่น: [คำที่ได้ยิน, คำตอบ (สุ่ม), ท่าบอท]
  var CHAT = [
    [['ทดสอบ', 'เทส', 'test', 'ลองดู', 'ลองพูด'], ['ได้ยินชัดเจนครับ ทดสอบผ่าน', 'ได้ยินครับ ไมค์ใช้ได้ดี', 'รับทราบครับ ลองสั่งปลุกคอม หรือเช็คสถานะดูก็ได้นะ'], 'done'],
    [['สวัสดี', 'หวัดดี', 'วัดดี', 'สวัสดิ์ดี', 'ดีจ้า', 'ดีครับ', 'ดีค่ะ', 'hello', 'hi', 'ฮัลโหล', 'อรุณสวัสดิ์'], ['สวัสดีครับ วันนี้ให้ช่วยอะไรดี', 'หวัดดีครับ น้องคุมพร้อมแล้ว', 'สวัสดีครับ คอมยังอยู่ดีนะ'], 'done'],
    [['ชื่ออะไร', 'เป็นใคร', 'คือใคร'], ['ผมชื่อน้องคุม ปีศาจน้อยประจำร้านครับ', 'น้องคุมครับ คอยเฝ้าคอมให้'], 'on'],
    [['ขอบคุณ', 'ขอบใจ', 'thank'], ['ยินดีครับ', 'ด้วยความยินดีครับ', 'สบายมากครับ'], 'done'],
    [['เก่งมาก', 'เก่ง', 'น่ารัก', 'เจ๋ง', 'สุดยอด', 'ดีมาก'], ['เขินเลยครับ', 'ขอบคุณครับ ดีใจจัง', 'ฮิๆ ชมแบบนี้เดี๋ยวลอยนะ'], 'done'],
    [['สบายดีไหม', 'เป็นไงบ้าง', 'เป็นยังไงบ้าง', 'โอเคไหม'], ['สบายดีครับ เดินเล่นเฝ้าคอมอยู่', 'ดีครับ วันนี้คอมก็ยังไหวอยู่'], 'on'],
    [['ทำอะไรอยู่', 'ทำไรอยู่'], ['เดินเล่นเฝ้าคอมอยู่ครับ', 'นั่งรอคำสั่งอยู่ครับ'], 'on'],
    [['เหนื่อย', 'ง่วง', 'เพลีย'], ['พักบ้างนะครับ เดี๋ยวผมเฝ้าคอมให้', 'งานหนักไหมครับ พักสายตาหน่อยนะ'], 'sleep'],
    [['มุก', 'ตลก', 'ขำ', 'joke'], ['ทำไมคอมไม่เคยหิว เพราะมีไบต์อยู่แล้วครับ', 'คอมพิวเตอร์ชอบเต้นอะไร ซอฟต์แวร์ไงครับ', 'ผมไม่กลัวผีนะ เพราะผมเป็นปีศาจเอง'], 'done'],
    [['ฝันดี', 'ราตรีสวัสดิ์', 'ไปนอน', 'บ๊ายบาย', 'บาย', 'ไปก่อน'], ['ฝันดีครับ', 'บ๊ายบายครับ เดี๋ยวผมเฝ้าร้านให้', 'แล้วเจอกันครับ'], 'sleep'],
    [['กินข้าว', 'หิว'], ['ผมกินไฟอย่างเดียวครับ', 'ไปกินข้าวก่อนเลยครับ เดี๋ยวผมดูคอมให้'], 'on'],
    [['รัก', 'คิดถึง'], ['รักเจ้าของร้านเหมือนกันครับ', 'คิดถึงเหมือนกันครับ'], 'done'],
    [['ดีขึ้น', 'ใช้ได้', 'เยี่ยม', 'เริ่มดี', 'ดีแล้ว', 'เวิร์ค', 'work'], ['เย้ ดีใจครับ', 'ขอบคุณครับ จะพยายามให้ดีขึ้นอีก'], 'done'],
    [['เบื่อ', 'เหงา'], ['ลองพูดว่า เล่ามุกหน่อย ดูไหมครับ', 'ผมอยู่ตรงนี้นะครับ'], 'on'],
    [['โง่', 'บ้า', 'แย่'], ['ขอโทษครับ เดี๋ยวผมพยายามใหม่', 'งื้อ ผมจะตั้งใจกว่านี้ครับ'], 'bad']
  ];
  function chat(t) {
    for (var i = 0; i < CHAT.length; i++) if (has(t, CHAT[i][0])) { var r = CHAT[i][1]; return { cmd: 'chat', reply: r[Math.floor(Math.random() * r.length)], mood: CHAT[i][2] }; }
    return null;
  }
  var QUESTION = /(ไหม|มั้ย|หรือเปล่า|รึเปล่า|หรือยัง|ป่าว|ปะ)$/;
  var DIGIT = { 'ศูนย์': 0, 'หนึ่ง': 1, 'เอ็ด': 1, 'สอง': 2, 'ยี่': 2, 'สาม': 3, 'สี่': 4, 'ห้า': 5, 'หก': 6, 'เจ็ด': 7, 'แปด': 8, 'เก้า': 9 };

  // "เปิด" มีคำว่า "ปิด" ซ่อนอยู่ → เปลี่ยน "เปิด" เป็น @ ก่อน จะได้ไม่สับสนกัน
  function norm(s) { return (s || '').toLowerCase().replace(/[\s.,!?'"“”]+/g, '').replace(/ๆ/g, '').replace(/เปิด/g, '@'); }
  function has(t, list) { for (var i = 0; i < list.length; i++) if (t.indexOf(norm(list[i])) >= 0) return true; return false; }

  // อ่านตัวเลขจากคำพูด: "50", "ห้าสิบ", "เจ็ดสิบห้า", "ร้อย", "ครึ่ง", "สุด"
  function number(t) {
    var m = t.match(/(\d{1,3})/); if (m) return +m[1];
    if (/ครึ่ง/.test(t)) return 50;
    if (/(เต็ม|สุด|มากสุด|ร้อย)/.test(t) && !/(มืดสุด|น้อยสุด|ต่ำสุด)/.test(t)) return 100;
    if (/(มืดสุด|น้อยสุด|ต่ำสุด)/.test(t)) return 10;
    var w = t.match(/((?:ศูนย์|หนึ่ง|เอ็ด|สอง|ยี่|สาม|สี่|ห้า|หก|เจ็ด|แปด|เก้า)?สิบ(?:ศูนย์|หนึ่ง|เอ็ด|สอง|สาม|สี่|ห้า|หก|เจ็ด|แปด|เก้า)?)/);
    if (w) {
      var s = w[1], p = s.split('สิบ');
      return (p[0] ? DIGIT[p[0]] : 1) * 10 + (p[1] ? DIGIT[p[1]] : 0);
    }
    return null;
  }
  function clamp10(v) { return Math.max(10, Math.min(100, Math.round(v / 10) * 10)); }

  // v1.6 เพลง/จอคอม — เช็กก่อนคำสั่งเดิม ("ปิดจอ" ≠ ปิดคอม, "เปิดเพลงที่คอม" ≠ เปิดคอม)
  var PC_WHERE = /(ที่|บน|ใน|ของ)?(คอม(พิวเตอร์)?(ร้าน)?|ร้าน|ลำโพง(ร้าน)?)/;
  function musicQuery(raw) {
    return (raw || '').replace(/^\s*(ช่วย|ขอ)?\s*(เปิด|เล่น|ฟัง|หา|ค้น)?\s*(เพลง|ยูทูป|ยูทูบ|youtube|มิวสิค|music)\s*(ใน|ทาง|จาก)?\s*(ยูทูป|ยูทูบ|youtube)?(\s*มิวสิค|\s*music)?/i, '')
      .replace(/(ที่|บน|ใน|ของ)\s*(คอม(พิวเตอร์)?\s*(ร้าน)?|ร้าน|ลำโพง\s*(ร้าน)?|มือถือ)/g, '').replace(/ลำโพงร้าน/g, '')
      .replace(/(ให้)?\s*(หน่อย|ที|ครับ|ค่ะ|คะ|นะ|จ้า|จ้ะ)\s*$/g, '').replace(/(ให้)?\s*(หน่อย|ที|ครับ|ค่ะ|คะ|นะ|จ้า|จ้ะ)\s*$/g, '').replace(/\s+/g, ' ').trim();
  }
  function media(t, raw) {
    if (/(ไม่|อย่า|ห้าม)(ต้อง)?(เพิ่ง)?(ให้)?(ปิด|ดับ)(หน้า)?จอ/.test(t)) return { cmd: 'none' };
    if (/(ปิด|ดับ)(หน้า)?จอ|จอดับเลย|ให้จอดับ/.test(t) && !QUESTION.test(t)) return { cmd: 'pcscr', value: 'off' };
    if (/(@|ปลุก)(หน้า)?จอ|ให้จอติด|จอติดที/.test(t) && !QUESTION.test(t)) return { cmd: 'pcscr', value: 'on' };
    if (/จอ/.test(t) && QUESTION.test(t) && /(ดับ|@|ติด|หรี่)/.test(t) && !/(สว่าง|แสง)/.test(t)) return { cmd: 'pcscr', value: '?' };
    if (/((ดู|ส่อง|แคป|ขอ|ถ่าย)(ภาพ|รูป)?(หน้า)?จอ|ภาพหน้าจอ|รูปหน้าจอ|หน้าจอคอม(ตอนนี้)?(เป็นไง|เป็นยังไง|ทำอะไร))/.test(t)) return { cmd: 'shot' };
    if (/(เพลงต่อไป|เพลงถัดไป|ข้ามเพลง|เปลี่ยนเพลง|nextsong|^next$|^ข้าม$|^ต่อไป$)/.test(t)) return { cmd: 'mctl', value: 'next' };
    if (/(หยุดเพลง|พักเพลง|ปิดเพลง|หยุดเล่น|pause|^หยุด$|^หยุดก่อน$|^เล่นต่อ$|^@เพลงต่อ$|^เพลงต่อ$)/.test(t)) return { cmd: 'mctl', value: 'pause' };
    if (/(ดังขึ้น|ดังอีก|ดังหน่อย|เพิ่มเสียง|เร่งเสียง|เสียงดัง)/.test(t)) return { cmd: 'mctl', value: 'up' };
    if (/(เบาลง|เบาหน่อย|เบาอีก|ลดเสียง|เสียงเบา|เบาเสียง|หรี่เสียง)/.test(t)) return { cmd: 'mctl', value: 'down' };
    if (/^(ช่วย|ขอ)?(@|เล่น|ฟัง|หา|ค้น)?(เพลง|ยูทูป|ยูทูบ|youtube|มิวสิค|music)/.test(t)) {
      var rest = t.replace(/^(ช่วย|ขอ)?(@|เล่น|ฟัง|หา|ค้น)?/, '');
      return { cmd: 'music', value: { q: musicQuery(raw), where: PC_WHERE.test(rest) ? 'pc' : /มือถือ/.test(t) ? 'phone' : '' } };
    }
    return null;
  }

  function parse(raw) {
    var t = norm(raw);
    if (!t) return null;
    var md = media(t, raw); if (md) return md.cmd === 'none' ? null : md;
    if (/(ไม่|อย่า|ห้าม)(ต้อง)?(เพิ่ง)?(ให้)?(คอม)?(ปิด|สลีป|หลับ|นอน|ชัตดาวน์|รีสตา|รีบู|restart)/.test(t)) return { cmd: 'stay' };   // v1.4: ปฏิเสธ = ยกเลิกที่ค้าง (แอปจะบอกถ้าไม่มีอะไรค้าง)
    if (/(ไม่|อย่า)(ต้อง)?(เพิ่ง)?ปลุก/.test(t)) return null;
    if (/ยกเลิก/.test(t)) return { cmd: 'stay' };
    if (/(ฝันดี|ราตรีสวัสดิ์|บ๊ายบาย|ไปนอน|นอนแล้ว)/.test(t) && !/คอม/.test(t)) return chat(t);   // v1.4: บอกลาบอท ≠ สั่งคอมหลับ                 // ประโยคปฏิเสธ = ไม่ทำอะไร
    if (/หรี่เอง|หรี่อัตโนมัติ|หรี่อัตโน/.test(t)) return { cmd: 'dim', value: !/(ปิด|ไม่ต้อง|ยกเลิก|เลิก)/.test(t) };
    var n = number(t);
    if (n !== null && /(สว่าง|ความสว่าง|จอ|แสง|เปอร์เซ็น|%)/.test(t)) return { cmd: 'bright', value: clamp10(n) };
    if (has(t, WORDS.brighter)) return { cmd: 'brighter' };
    if (has(t, WORDS.dimmer)) return { cmd: 'dimmer' };
    if (has(t, WORDS.stay)) return { cmd: 'stay' };
    if (has(t, WORDS.help)) return { cmd: 'help' };
    if (has(t, WORDS.restart)) return { cmd: 'restart' };   // v1.5 (ก่อน ปลุก/ปิด: "ปิดแล้วเปิดใหม่")
    if (t.indexOf('ปลุก') >= 0) return { cmd: 'wake' };
    if (QUESTION.test(t) && /(@|ตื่น|อยู่|หลับ|ทำงาน)/.test(t)) return { cmd: 'status' };   // "คอมเปิดอยู่ไหม" = ถามสถานะ
    if (has(t, WORDS.shutdown)) return { cmd: 'shutdown' };
    if (has(t, WORDS.sleep)) return { cmd: 'sleep' };
    if (has(t, WORDS.wake)) return { cmd: 'wake' };
    if (has(t, WORDS.status)) return { cmd: 'status' };
    return chat(t);
  }

  var Rec = window.SpeechRecognition || window.webkitSpeechRecognition, cur = null, stopped = false;
  // listen(cb, {hold:true}) = ฟังไปเรื่อยๆ จนกว่าจะเรียก stop() (กดค้างแล้วพูด)
  // listen(cb)              = แตะครั้งเดียว: ได้ยินประโยคแรกแล้วจบ / ไม่ได้ยินอะไรจะฟังต่อเองจนครบ ~10 วิ
  function listen(cb, opts) {
    opts = opts || {};
    if (!Rec) { cb.onError && cb.onError('unsupported'); cb.onEnd && cb.onEnd(); return null; }
    if (cur) { try { cur.abort(); } catch (e) {} }
    stopped = false;
    var hold = !!opts.hold, deadline = Date.now() + (hold ? 30000 : 10000), finished = false, ready = false, lastErr = null;
    var finalText = '', interim = '', alts = [];
    function finish() {
      if (finished) return; finished = true;
      var text = (finalText + ' ' + interim).replace(/\s+/g, ' ').trim(), intent = parse(text);
      for (var i = 0; i < alts.length && !intent; i++) { intent = parse(alts[i]); if (intent) text = alts[i]; }
      if (!text && lastErr && lastErr !== 'no-speech' && lastErr !== 'aborted') cb.onError && cb.onError(lastErr);
      else cb.onFinal && cb.onFinal(text, intent, !text);
      cb.onEnd && cb.onEnd();
    }
    function round() {
      var r = new Rec(); cur = r;
      r.lang = 'th-TH'; r.interimResults = true; r.maxAlternatives = 4; r.continuous = hold;
      r.onaudiostart = function () { if (!ready) { ready = true; cb.onReady && cb.onReady(); } };
      r.onresult = function (ev) {
        interim = '';
        for (var i = ev.resultIndex; i < ev.results.length; i++) {
          var res = ev.results[i];
          if (res.isFinal) { finalText += ' ' + res[0].transcript; alts = []; for (var j = 1; j < res.length; j++) alts.push(res[j].transcript); }
          else interim += res[0].transcript;
        }
        cb.onInterim && cb.onInterim((finalText + ' ' + interim).trim());
        if ((!hold || (opts.endOnFinal && opts.endOnFinal())) && finalText.trim()) { stopped = true; try { r.stop(); } catch (e) {} }
      };
      r.onerror = function (ev) { lastErr = ev.error || 'error'; };
      r.onend = function () {
        cur = null;
        var heardSomething = (finalText + interim).trim().length > 0;
        var retry = !stopped && Date.now() < deadline && (lastErr === null || lastErr === 'no-speech' || lastErr === 'aborted') && (hold || !heardSomething);
        if (retry) { lastErr = null; setTimeout(round, 120); return; }   // มือถือตัดการฟังเอง → ฟังต่อ
        finish();
      };
      try { r.start(); } catch (e) { lastErr = 'start'; finish(); }
    }
    round();
    return true;
  }
  function stop() { stopped = true; if (cur) { try { cur.stop(); } catch (e) {} } }

  var thVoice = null;
  function pickVoice() {
    if (!window.speechSynthesis) return;
    var v = speechSynthesis.getVoices();
    for (var i = 0; i < v.length; i++) if (/^th/i.test(v[i].lang)) { thVoice = v[i]; return; }
  }
  if (window.speechSynthesis) { pickVoice(); speechSynthesis.onvoiceschanged = pickVoice; }
  function say(text) {
    if (!window.speechSynthesis || !text) return;
    try {
      speechSynthesis.cancel();
      var u = new SpeechSynthesisUtterance(text); u.lang = 'th-TH'; if (thVoice) u.voice = thVoice; u.rate = 1.05; u.pitch = 1.15;
      speechSynthesis.speak(u);
    } catch (e) {}
  }

  window.KumVoice = { parse: parse, musicQuery: musicQuery, listen: listen, stop: stop, say: say, supported: !!Rec };
})();
