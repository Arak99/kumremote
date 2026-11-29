using System; using SabaijaiMic;
class QrDump { static void Main(string[] a) { var m = Qr.Encode(a[0]); int n = m.GetLength(0); for (int y=0;y<n;y++){ var s=new char[n]; for(int x=0;x<n;x++) s[x]=m[y,x]?'1':'0'; Console.WriteLine(new string(s)); } } }
