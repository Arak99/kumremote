using System; using SabaijaiMic;
class BrowserTest { static int pass=0,fail=0; static void Ok(bool c,string n){ if(c){pass++;Console.WriteLine("PASS "+n);}else{fail++;Console.WriteLine("FAIL "+n);} }
  static void Main(){
    string cable="{0.0.1.00000000}.{cable-guid}";
    string a="{\"browser\":{\"x\":1},\"media\":{\"audio_input\":{\"user_preference_ranking\":[\"{0.0.1.00000000}.{womic}\",\"default\"]},\"default_audio_capture_device\":\"{0.0.1.00000000}.{womic}\",\"video_input\":{\"user_preference_ranking\":[\"cam1\"]}},\"profile\":{\"name\":\"บุคคล 1\",\"n\":13371234567890123}}";
    Ok(BrowserMic.Pinned(a,cable),"detects other mic pinned");
    string f=BrowserMic.Unpin(a);
    Ok(!BrowserMic.Pinned(f,cable),"after fix not pinned");
    Ok(f.Contains("\"user_preference_ranking\":[]") && f.Contains("\"default_audio_capture_device\":\"\""),"keys cleared");
    Ok(f.Contains("\"video_input\":{\"user_preference_ranking\":[\"cam1\"]}"),"camera choice untouched");
    Ok(f.Length==a.Length-("\"{0.0.1.00000000}.{womic}\",\"default\"".Length)-("{0.0.1.00000000}.{womic}".Length),"nothing else changed (length)");
    Ok(Json.Parse(f)!=null,"still valid json");
    Ok(!BrowserMic.Pinned("{\"media\":{\"audio_input\":{\"user_preference_ranking\":[\""+cable+"\"]}}}",cable),"cable already first = ok");
    Ok(!BrowserMic.Pinned("{\"profile\":{}}",cable),"no setting = ok");
    Ok(!BrowserMic.Pinned("{\"media\":{\"default_audio_capture_device\":\"default\"}}",cable),"default = ok");
    // แก้ไฟล์จริงในโฟลเดอร์ทดลอง
    string root=System.IO.Path.Combine(System.IO.Path.GetTempPath(),"brtest_"+DateTime.Now.Ticks); System.IO.Directory.CreateDirectory(System.IO.Path.Combine(root,"Default")); System.IO.Directory.CreateDirectory(System.IO.Path.Combine(root,"Profile 2")); System.IO.Directory.CreateDirectory(System.IO.Path.Combine(root,"System Profile"));
    System.IO.File.WriteAllText(System.IO.Path.Combine(root,"Default","Preferences"),a); System.IO.File.WriteAllText(System.IO.Path.Combine(root,"Profile 2","Preferences"),"{\"media\":{}}"); System.IO.File.WriteAllText(System.IO.Path.Combine(root,"System Profile","Preferences"),a);
    var b=new BrowserMic.Browser{Name="Test",Exe="no_such_browser_proc",UserData=root};
    Ok(BrowserMic.Profiles(b).Count==2,"profiles = Default + Profile N only");
    Ok(BrowserMic.Fix(b,cable)==1,"fixed 1 file");
    Ok(!BrowserMic.Pinned(System.IO.File.ReadAllText(System.IO.Path.Combine(root,"Default","Preferences")),cable),"file fixed on disk");
    Ok(System.IO.File.Exists(System.IO.Path.Combine(root,"Default","Preferences.before-PhoneMic.bak")),"backup kept");
    Ok(BrowserMic.Fix(b,cable)==0,"second run changes nothing");
    Console.WriteLine("passed="+pass+" failed="+fail); Environment.Exit(fail>0?1:0); } }
