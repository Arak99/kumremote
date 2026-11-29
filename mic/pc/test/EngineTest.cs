// ทดสอบตัวรับเสียงฝั่งคอมด้วยมือถือปลอม (รันด้วย mono ในเครื่องคลาวด์ / หรือบน Windows)
using System; using System.IO; using System.Net; using System.Net.Sockets; using System.Net.WebSockets; using System.Text; using System.Threading; using SabaijaiMic;
class EngineTest {
  static int pass=0, fail=0;
  static void Ok(bool c, string n){ if(c){pass++;Console.WriteLine("PASS "+n);} else {fail++;Console.WriteLine("FAIL "+n);} }
  static void SendT(Stream s,string t){ var b=Encoding.UTF8.GetBytes(t); Proto.WriteFrame(s,0,b,b.Length); }
  static string ReadT(Stream s){ byte k; var d=Proto.ReadFrame(s,out k); return Encoding.UTF8.GetString(d); }
  static byte[] PcmPacket(ushort seq,int n,double amp){ var p=new byte[3+n*2]; p[0]=1; p[1]=(byte)seq; p[2]=(byte)(seq>>8); for(int i=0;i<n;i++){ short v=(short)(amp*Math.Sin(2*Math.PI*1000*i/48000.0)); p[3+i*2]=(byte)v; p[4+i*2]=(byte)(v>>8);} return p; }
  static void Main(string[] args){
    string relay = args.Length>0? args[0] : "ws://127.0.0.1:8787/mic/";
    string codeb = args.Length>1? args[1] : "http://127.0.0.1:8787/mic/code/";
    string dir=Path.Combine(Path.GetTempPath(),"sbjmic_test_"+DateTime.Now.Ticks); 
    var e=new Engine(dir); e.TcpPort=47921; e.UdpPort=47920; e.RelayBase=relay; e.CodeBase=codeb;
    bool askAnswer=true; string askedName=null; int askDelay=0; e.AskApprove = n => { askedName=n; Thread.Sleep(askDelay); return askAnswer; };
    e.Start(); Thread.Sleep(1500);
    Ok(File.Exists(Path.Combine(dir,"settings.json")) && e.S.key.Length==32 && e.S.pc.Length==16, "settings created with pc id + key");
    // discovery
    var u=new UdpClient(); u.Client.ReceiveTimeout=2000; var q=Encoding.ASCII.GetBytes(Proto.DiscoveryAsk); u.Send(q,q.Length,new IPEndPoint(IPAddress.Loopback,47920));
    var from=new IPEndPoint(IPAddress.Any,0); string here=Encoding.UTF8.GetString(u.Receive(ref from)); var hj=Json.Parse(here);
    Ok(Json.Str(hj,"t")=="here" && Json.Str(hj,"pc")==e.S.pc && Json.Str(hj,"port")=="47921","discovery reply "+here);
    var junk=Encoding.ASCII.GetBytes("hello?"); u.Send(junk,junk.Length,new IPEndPoint(IPAddress.Loopback,47920)); 
    try{ u.Receive(ref from); Ok(false,"junk udp ignored"); }catch(SocketException){ Ok(true,"junk udp ignored"); }
    // TCP: ask -> approved -> welcome with key
    var c=new TcpClient("127.0.0.1",47921); var s=c.GetStream(); var hello=Json.Parse(ReadT(s));
    Ok(Json.Str(hello,"t")=="hello" && Json.Str(hello,"nonce").Length==32,"tcp hello with nonce");
    SendT(s,Json.Make("t","ask","phone","ph1","pname","Galaxy ทดสอบ","via","wifi")); var w=Json.Parse(ReadT(s));
    Ok(Json.Str(w,"t")=="welcome" && Json.Str(w,"key")==e.S.key && askedName=="Galaxy ทดสอบ","ask approved -> welcome with key");
    Ok(e.Active!=null && e.Active.PhoneName=="Galaxy ทดสอบ" && e.S.phones.Count==1,"phone active + saved");
    for(int i=0;i<10;i++){ var p=PcmPacket((ushort)i,960,16000); Proto.WriteFrame(s,1,p,p.Length);} Thread.Sleep(300);
    Ok(e.Jb.Buffered>=1920 && e.Jb.Buffered<=6720 && e.Level>0.4,"audio reaches jitter buffer, burst trimmed to low delay ("+e.Jb.Buffered+" samples, level "+e.Level.ToString("0.00")+")");
    var outb=new short[960]; e.Jb.Pull(outb,960); Ok(Math.Abs(outb[12])>1000 || Math.Abs(outb[100])>1000,"pull gives non-silent audio");
    SendT(s,"{\"t\":\"ping\"}"); Ok(ReadT(s).Contains("pong"),"ping/pong");
    SendT(s,"{\"t\":\"mute\",\"on\":true}"); Thread.Sleep(200); Ok(e.Active.Muted,"mute flag");
    c.Close(); Thread.Sleep(500); Ok(e.Active==null,"close -> no active");
    // TCP auth with key
    c=new TcpClient("127.0.0.1",47921); s=c.GetStream(); hello=Json.Parse(ReadT(s));
    SendT(s,Json.Make("t","auth","phone","ph1","pname","Galaxy ทดสอบ","mac",Proto.Mac(e.S.key,Json.Str(hello,"nonce")),"via","usb")); var okm=Json.Parse(ReadT(s));
    Ok(Json.Str(okm,"t")=="ok" && e.Active!=null && e.Active.Via=="usb","auth with key ok (via usb)");
    // wrong mac
    var c2=new TcpClient("127.0.0.1",47921); var s2=c2.GetStream(); ReadT(s2);
    SendT(s2,Json.Make("t","auth","phone","ph9","pname","คนแปลกหน้า","mac","00")); Ok(ReadT(s2).Contains("badkey"),"wrong key rejected"); c2.Close();
    // ask denied
    askAnswer=false; c2=new TcpClient("127.0.0.1",47921); s2=c2.GetStream(); ReadT(s2);
    SendT(s2,Json.Make("t","ask","phone","ph8","pname","ไม่ให้")); Ok(ReadT(s2).Contains("denied"),"ask denied"); c2.Close(); askAnswer=true;
    Ok(e.Active!=null && e.Active.PhoneId=="ph1","denied attempt did not disturb active phone");
    // กดอนุญาตช้า 12 วิ (เกินตัวตัดสาย 8 วิ) ต้องยังจับคู่ได้
    askDelay=12000; var c5=new TcpClient("127.0.0.1",47921); var s5=c5.GetStream(); s5.ReadTimeout=20000; ReadT(s5);
    SendT(s5,Json.Make("t","ask","phone","ph5","pname","กดช้า")); string slow=""; try{ slow=ReadT(s5);}catch{}
    Ok(slow.Contains("welcome"),"slow approval (12s) still pairs: "+(slow.Length>40?slow.Substring(0,40):slow)); askDelay=0;
    SendT(s5,"{\"t\":\"pause\",\"on\":true}"); Thread.Sleep(300); Ok(e.Active!=null && e.Active.PhoneId=="ph5" && e.Active.Paused,"pause flag from phone"); c5.Close(); Thread.Sleep(300);
    // ให้ ph1 กลับมาเป็นตัวหลัก
    c.Close(); c=new TcpClient("127.0.0.1",47921); s=c.GetStream(); hello=Json.Parse(ReadT(s));
    SendT(s,Json.Make("t","auth","phone","ph1","pname","Galaxy ทดสอบ","mac",Proto.Mac(e.S.key,Json.Str(hello,"nonce")),"via","usb")); ReadT(s);
    // watchdog: silent connection dropped after ~8s
    var c3=new TcpClient("127.0.0.1",47921); ReadT(c3.GetStream());
    // keep ph1 alive with pings while waiting
    for(int i=0;i<10;i++){ SendT(s,"{\"t\":\"ping\"}"); ReadT(s); Thread.Sleep(1000);} 
    bool dropped=false; try{ c3.GetStream().ReadTimeout=1000; byte k; Proto.ReadFrame(c3.GetStream(),out k);}catch{dropped=true;}
    Ok(dropped,"idle connection dropped by watchdog"); Ok(e.Active!=null,"pinging phone kept alive");
    // remove phone -> blocked -> needs approval
    e.RemovePhone("ph1"); Thread.Sleep(300); Ok(e.Active==null && e.S.blocked.Contains("ph1") && !e.S.phones.Exists(x=>x.id=="ph1"),"remove phone kicks + blocks");
    askedName=null; askAnswer=false; c=new TcpClient("127.0.0.1",47921); s=c.GetStream(); hello=Json.Parse(ReadT(s));
    SendT(s,Json.Make("t","auth","phone","ph1","pname","Galaxy ทดสอบ","mac",Proto.Mac(e.S.key,Json.Str(hello,"nonce")))); 
    Ok(ReadT(s).Contains("denied") && askedName!=null && askedName.Contains("เคยลบ"),"removed phone must be approved again"); c.Close(); askAnswer=true;
    // code registered
    for(int i=0;i<20 && e.Code==null;i++) Thread.Sleep(250);
    Ok(e.Code!=null && e.Code.Length==6,"6-digit code registered: "+e.Code);
    var info=new WebClient{Encoding=Encoding.UTF8}.DownloadString(codeb+e.Code); var ij=Json.Parse(info);
    Ok(Json.Str(ij,"key")==e.S.key && Json.Str(ij,"pc")==e.S.pc,"code lookup returns key");
    // relay path
    for(int i=0;i<40 && !e.RelayOk;i++) Thread.Sleep(250); Ok(e.RelayOk,"pc connected to relay");
    var ph=new ClientWebSocket(); ph.ConnectAsync(new Uri(relay+Proto.Room(e.S.key)+"/ws?role=phone"),CancellationToken.None).Wait();
    var rb=new byte[65536]; Func<string> rx = () => { var t=ph.ReceiveAsync(new ArraySegment<byte>(rb),CancellationToken.None); if(!t.Wait(4000)) return "TIMEOUT"; return Encoding.UTF8.GetString(rb,0,t.Result.Count); };
    Action<string> tx = m => ph.SendAsync(new ArraySegment<byte>(Encoding.UTF8.GetBytes(m)),WebSocketMessageType.Text,true,CancellationToken.None).Wait();
    string first=rx(); Ok(first.Contains("\"peer\"") && first.Contains("true"),"phone sees pc on relay: "+first);
    tx("{\"t\":\"hi\"}"); var rh=Json.Parse(rx()); Ok(Json.Str(rh,"t")=="hello","hello over relay");
    askedName=null; tx(Json.Make("t","auth","phone","ph2","pname","มือถือเน็ต","mac",Proto.Mac(e.S.key,Json.Str(rh,"nonce")),"via","net"));
    var rok=rx(); Ok(rok.Contains("\"ok\"") && e.Active!=null && e.Active.PhoneName=="มือถือเน็ต" && !e.Active.Link.Local,"auth over relay ok");
    var st=new Proto.AdpcmState(); var pcm=new short[960]; for(int i=0;i<960;i++) pcm[i]=(short)(14000*Math.Sin(2*Math.PI*500*i/24000.0));
    int before=e.Jb.Buffered; for(int i=0;i<5;i++){ var a=Proto.AdpcmEncode(pcm,960,st); var p=new byte[3+a.Length]; p[0]=2; p[1]=(byte)i; Buffer.BlockCopy(a,0,p,3,a.Length); ph.SendAsync(new ArraySegment<byte>(p),WebSocketMessageType.Binary,true,CancellationToken.None).Wait(); }
    Thread.Sleep(600); Ok(e.Jb.Buffered-before>=9000 && e.Level>0.3,"adpcm audio over relay arrives ("+e.Jb.Buffered+")");
    tx("{\"t\":\"ping\"}"); Ok(rx().Contains("pong"),"ping over relay");
    ask_ask_relay: tx(Json.Make("t","ask","phone","ph3","pname","x")); Ok(rx().Contains("denied"),"ask not allowed over internet");
    ph.Abort(); Thread.Sleep(1000); Ok(e.Active==null,"relay phone leaves -> no active");
    e.Stop();
    Console.WriteLine("passed="+pass+" failed="+fail); Environment.Exit(fail>0?1:0);
  }
}
