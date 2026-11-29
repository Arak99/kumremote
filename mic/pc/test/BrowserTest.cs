using System; using System.Collections.Generic; using System.IO; using SabaijaiMic;
class BrowserTest { static int pass=0,fail=0; static void Ok(bool c,string n){ if(c){pass++;Console.WriteLine("PASS "+n);}else{fail++;Console.WriteLine("FAIL "+n);} }
  static string Prefs(string ranking, string legacy){ return "{\"browser\":{\"x\":1},\"media\":{"+(ranking!=null?"\"audio_input\":{\"user_preference_ranking\":["+ranking+"]},":"")+(legacy!=null?"\"default_audio_capture_device\":\""+legacy+"\",":"")+"\"video_input\":{\"user_preference_ranking\":[\"cam1\"]}},\"profile\":{\"name\":\"บุคคล 1\",\"n\":13371234567890123}}"; }
  static void Main(){
    string cable="{0.0.1.00000000}.{cable}", wo="{0.0.1.00000000}.{womic}", gone="{0.0.1.00000000}.{unplugged}";
    var act=new Dictionary<string,string>{{cable,"CABLE Output (VB-Audio Virtual Cable)"},{wo,"WO Mic Device (WO Mic)"}};
    Ok(BrowserMic.PinnedTo(Prefs("\""+cable+"\",\"default\"","{0.0.1.00000000}.{womic}"),cable,act)==null,"Arak case: ranking = cable, old legacy = WO Mic → OK (no false alarm)");
    Ok(BrowserMic.PinnedTo(Prefs("\""+wo+"\"",null),cable,act)=="WO Mic Device (WO Mic)","ranking = other plugged-in mic → warn with its name");
    Ok(BrowserMic.PinnedTo(Prefs("\""+gone+"\"",null),cable,act)==null,"ranking = unplugged/unknown mic → no warning");
    Ok(BrowserMic.PinnedTo(Prefs("",wo),cable,act)==null,"empty ranking (= default) → OK even if legacy old");
    Ok(BrowserMic.PinnedTo(Prefs(null,wo),cable,act)=="WO Mic Device (WO Mic)","no ranking, legacy = other mic → warn");
    Ok(BrowserMic.PinnedTo(Prefs(null,"default"),cable,act)==null,"legacy default → OK");
    Ok(BrowserMic.PinnedTo("{\"profile\":{}}",cable,act)==null,"nothing set → OK");
    Ok(BrowserMic.PinnedTo(Prefs("\"default\"",null),cable,act)==null,"ranking default → OK");
    string a=Prefs("\""+wo+"\",\"default\"",wo); string f=BrowserMic.Unpin(a);
    Ok(BrowserMic.PinnedTo(f,cable,act)==null,"after fix not pinned");
    Ok(f.Contains("\"user_preference_ranking\":[]") && f.Contains("\"default_audio_capture_device\":\"\""),"keys cleared");
    Ok(f.Contains("\"video_input\":{\"user_preference_ranking\":[\"cam1\"]}"),"camera choice untouched");
    Ok(Json.Parse(f)!=null,"still valid json");
    string root=Path.Combine(Path.GetTempPath(),"brtest_"+DateTime.Now.Ticks); Directory.CreateDirectory(Path.Combine(root,"Default")); Directory.CreateDirectory(Path.Combine(root,"Profile 2")); Directory.CreateDirectory(Path.Combine(root,"System Profile"));
    File.WriteAllText(Path.Combine(root,"Default","Preferences"),a); File.WriteAllText(Path.Combine(root,"Profile 2","Preferences"),Prefs("\""+cable+"\"",wo)); File.WriteAllText(Path.Combine(root,"System Profile","Preferences"),a);
    var b=new BrowserMic.Browser{Name="Test",Exe="no_such_browser_proc",UserData=root};
    Ok(BrowserMic.Profiles(b).Count==2,"profiles = Default + Profile N only");
    Ok(BrowserMic.Fix(b,cable,act)==1,"fixed only the profile that really uses another mic");
    Ok(BrowserMic.PinnedTo(File.ReadAllText(Path.Combine(root,"Default","Preferences")),cable,act)==null,"file fixed on disk");
    Ok(File.ReadAllText(Path.Combine(root,"Profile 2","Preferences")).Contains(cable),"correct profile left untouched");
    Ok(File.Exists(Path.Combine(root,"Default","Preferences.before-PhoneMic.bak")),"backup kept");
    Ok(BrowserMic.Fix(b,cable,act)==0,"second run changes nothing");
    Console.WriteLine("passed="+pass+" failed="+fail); Environment.Exit(fail>0?1:0); } }
