using System; using System.IO; using SabaijaiMic;
class ProtoTest {
  static int pass=0, fail=0;
  static void Ok(bool c, string n){ if(c){pass++;Console.WriteLine("PASS "+n);} else {fail++;Console.WriteLine("FAIL "+n);} }
  static void Main(){
    // ADPCM: sine 440Hz 24k, SNR
    var st=new Proto.AdpcmState(); int n=960; var pcm=new short[n]; double err=0,sig=0; 
    var all=new System.Collections.Generic.List<short>(); var dec=new System.Collections.Generic.List<short>();
    for(int blk=0;blk<20;blk++){ for(int i=0;i<n;i++){ int t=blk*n+i; pcm[i]=(short)(12000*Math.Sin(2*Math.PI*440*t/24000.0)); all.Add(pcm[i]); }
      var e=Proto.AdpcmEncode(pcm,n,st); Ok(e.Length==484 || blk>0, "adpcm size 484"); dec.AddRange(Proto.AdpcmDecode(e,0,e.Length)); }
    for(int i=0;i<all.Count;i++){ double d=all[i]-dec[i]; err+=d*d; sig+=(double)all[i]*all[i]; }
    double snr=10*Math.Log10(sig/err); Console.WriteLine("snr="+snr.ToString("0.0")); Ok(snr>20,"adpcm snr > 20dB");
    // packet decode adpcm -> 48k doubles length
    var st2=new Proto.AdpcmState(); var e2=Proto.AdpcmEncode(pcm,n,st2); var p=new byte[3+e2.Length]; p[0]=2; Buffer.BlockCopy(e2,0,p,3,e2.Length);
    Ok(Proto.DecodeAudio(p).Length==1920,"adpcm packet -> 1920 samples @48k");
    var pp=new byte[3+1920]; pp[0]=1; pp[3]=0x34; pp[4]=0x12; var d48=Proto.DecodeAudio(pp); Ok(d48.Length==960 && d48[0]==0x1234,"pcm packet decode");
    Ok(Proto.DecodeAudio(new byte[]{9,0,0,1,2}).Length==0,"unknown type ignored");
    // HMAC known vector (RFC 4231 style simple): key "key", msg "The quick brown fox jumps over the lazy dog"
    Ok(Proto.Mac("key","The quick brown fox jumps over the lazy dog")=="f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8","hmac vector");
    Ok(Proto.Room("abc").Length==32,"room 32 hex");
    Console.WriteLine("room(abc)="+Proto.Room("abc"));
    var ms=new MemoryStream(); Proto.WriteFrame(ms,0,new byte[]{1,2,3},3); Proto.WriteFrame(ms,1,new byte[300],300); ms.Position=0; byte k;
    var f1=Proto.ReadFrame(ms,out k); Ok(k==0&&f1.Length==3&&f1[2]==3,"frame1"); var f2=Proto.ReadFrame(ms,out k); Ok(k==1&&f2.Length==300,"frame2");
    var j=Json.Parse(Json.Make("t","hello","n",5,"b",true)); Ok(Json.Str(j,"t")=="hello"&&Json.Str(j,"n")=="5"&&Json.Bool(j,"b"),"json");
    Ok(Json.Parse("not json")==null,"bad json null");
    Ok(Proto.Newer("1.10","1.9") && !Proto.Newer("1.1","1.1") && Proto.Newer("2.0","1.9") && !Proto.Newer(null,"1.0"),"version compare"); Ok(Proto.SameText("ab","ab")&&!Proto.SameText("ab","ac")&&!Proto.SameText(null,"a"),"sametext");
    Console.WriteLine("passed="+pass+" failed="+fail); Environment.Exit(fail>0?1:0);
  }
}
