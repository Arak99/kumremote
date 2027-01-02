// คอมจำลองสำหรับทดสอบแอป Android ในเครื่องจำลอง: ใช้ Engine ตัวจริง กุญแจคงที่ อนุญาตทุกครั้ง แล้วจดสิ่งที่ได้ยิน
using System; using System.IO; using System.Text; using System.Threading; using SabaijaiMic;
class FakePc {
  static void Main(string[] a) {
    // เฉพาะคอมจำลองบน Linux (mono อ่านใบรับรองของเครื่องทดสอบไม่ได้) — โปรแกรมจริงตรวจใบรับรองตามปกติ
    System.Net.ServicePointManager.ServerCertificateValidationCallback = (o1, c1, ch1, e1) => true;
    string dir = a[0]; int secs = int.Parse(a[1]); Directory.CreateDirectory(dir);
    File.WriteAllText(Path.Combine(dir, "settings.json"), "{\"pc\":\"e2e0e2e0e2e0e2e0\",\"key\":\"" + new string('k', 16) + "0123456789abcdef" + "\",\"name\":\"FAKE-PC\"}", Encoding.UTF8);
    Engine.TestCmds = true;
    var e = new Engine(dir); e.AskApprove = n => { Console.WriteLine("ASK " + n); return true; };
    e.Start();
    string lastKey = ""; long frames = 0; int lastBuf = 0;
    for (int i = 0; i < secs * 4; i++) {
      Thread.Sleep(250);
      var s = e.Active; var o = new short[480];
      int b = e.Jb.Buffered; while (e.Jb.Buffered >= 480) { e.Jb.Pull(o, 480); frames++; }
      string k = s == null ? "none" : (s.PhoneName + "|" + s.Via + "|" + (s.Link.Local ? "local" : "relay"));
      if (k != lastKey) { Console.WriteLine(DateTime.Now.ToString("HH:mm:ss") + " ACTIVE " + k); lastKey = k; }
      if (i % 20 == 0) Console.WriteLine(DateTime.Now.ToString("HH:mm:ss") + " pulled10ms=" + frames + " relay=" + e.RelayOk + " code=" + e.Code + " relayErr=" + e.RelayError + " codeErr=" + e.CodeError);
      File.WriteAllText(Path.Combine(dir, "code.txt"), e.Code ?? "");
    }
    Console.WriteLine("TOTAL pulled10ms=" + frames);
    e.Stop();
  }
}
