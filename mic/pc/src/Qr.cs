// PhoneMic (ไมค์มือถือ) — ตัวสร้าง QR (ไบต์, ระดับแก้ผิด M, รุ่น 1–10) เขียนเองตามมาตรฐาน ISO 18004
using System;
using System.Collections.Generic;
using System.Text;

namespace SabaijaiMic
{
    public static class Qr
    {
        // [รุ่น] = { ec ต่อบล็อก, จำนวนบล็อกกลุ่ม1, data กลุ่ม1, จำนวนบล็อกกลุ่ม2, data กลุ่ม2 }
        static readonly int[][] TableM = {
            null,
            new[]{10,1,16,0,0}, new[]{16,1,28,0,0}, new[]{26,1,44,0,0}, new[]{18,2,32,0,0}, new[]{24,2,43,0,0},
            new[]{16,4,27,0,0}, new[]{18,4,31,0,0}, new[]{22,2,38,2,39}, new[]{22,3,36,2,37}, new[]{26,4,43,1,44}
        };
        static readonly int[][] Align = {
            null, new int[0], new[]{6,18}, new[]{6,22}, new[]{6,26}, new[]{6,30}, new[]{6,34},
            new[]{6,22,38}, new[]{6,24,42}, new[]{6,26,46}, new[]{6,28,50}
        };

        static int DataCodewords(int v) { int[] t = TableM[v]; return t[1] * t[2] + t[3] * t[4]; }

        public static bool[,] Encode(string text)
        {
            byte[] data = Encoding.UTF8.GetBytes(text);
            int ver = 0;
            for (int v = 1; v <= 10; v++)
            {
                int cc = v < 10 ? 8 : 16;
                if (4 + cc + data.Length * 8 <= DataCodewords(v) * 8) { ver = v; break; }
            }
            if (ver == 0) throw new ArgumentException("ข้อความยาวเกินสำหรับ QR");
            // บิตข้อมูล
            var bits = new List<bool>();
            Action<int, int> add = (val, n) => { for (int i = n - 1; i >= 0; i--) bits.Add(((val >> i) & 1) != 0); };
            add(4, 4);
            add(data.Length, ver < 10 ? 8 : 16);
            foreach (byte b in data) add(b, 8);
            int cap = DataCodewords(ver) * 8;
            add(0, Math.Min(4, cap - bits.Count));
            while (bits.Count % 8 != 0) bits.Add(false);
            for (int p = 0; bits.Count < cap; p ^= 1) add(p == 0 ? 0xEC : 0x11, 8);
            byte[] dc = new byte[bits.Count / 8];
            for (int i = 0; i < bits.Count; i++) if (bits[i]) dc[i >> 3] |= (byte)(0x80 >> (i & 7));
            // แบ่งบล็อก + Reed–Solomon
            int[] t = TableM[ver];
            int ecLen = t[0];
            var blocks = new List<byte[]>(); var ecs = new List<byte[]>();
            byte[] div = RsDivisor(ecLen);
            int pos = 0;
            for (int g = 0; g < 2; g++)
            {
                int cnt = t[1 + g * 2], len = t[2 + g * 2];
                for (int k = 0; k < cnt; k++)
                {
                    byte[] blk = new byte[len]; Array.Copy(dc, pos, blk, 0, len); pos += len;
                    blocks.Add(blk); ecs.Add(RsRemainder(blk, div));
                }
            }
            var all = new List<byte>();
            int maxLen = 0; foreach (var b in blocks) maxLen = Math.Max(maxLen, b.Length);
            for (int i = 0; i < maxLen; i++) foreach (var b in blocks) if (i < b.Length) all.Add(b[i]);
            for (int i = 0; i < ecLen; i++) foreach (var e in ecs) all.Add(e[i]);

            int size = ver * 4 + 17;
            var m = new bool[size, size];      // [y, x]
            var fn = new bool[size, size];
            DrawFunction(m, fn, ver, size);
            DrawCodewords(m, fn, all.ToArray(), size);
            int bestMask = 0; long bestPen = long.MaxValue;
            for (int mask = 0; mask < 8; mask++)
            {
                ApplyMask(m, fn, mask, size);
                DrawFormat(m, fn, mask, size);
                long p = Penalty(m, size);
                if (p < bestPen) { bestPen = p; bestMask = mask; }
                ApplyMask(m, fn, mask, size);
            }
            ApplyMask(m, fn, bestMask, size);
            DrawFormat(m, fn, bestMask, size);
            return m;
        }

        static void Set(bool[,] m, bool[,] fn, int x, int y, bool dark) { m[y, x] = dark; fn[y, x] = true; }

        static void DrawFunction(bool[,] m, bool[,] fn, int ver, int size)
        {
            for (int i = 0; i < size; i++) { Set(m, fn, 6, i, i % 2 == 0); Set(m, fn, i, 6, i % 2 == 0); }
            Finder(m, fn, 3, 3, size); Finder(m, fn, size - 4, 3, size); Finder(m, fn, 3, size - 4, size);
            int[] a = Align[ver]; int n = a.Length;
            for (int i = 0; i < n; i++)
                for (int j = 0; j < n; j++)
                {
                    if ((i == 0 && j == 0) || (i == 0 && j == n - 1) || (i == n - 1 && j == 0)) continue;
                    for (int dy = -2; dy <= 2; dy++)
                        for (int dx = -2; dx <= 2; dx++)
                            Set(m, fn, a[i] + dx, a[j] + dy, Math.Max(Math.Abs(dx), Math.Abs(dy)) != 1);
                }
            DrawFormat(m, fn, 0, size);
            if (ver >= 7)
            {
                int rem = ver;
                for (int i = 0; i < 12; i++) rem = (rem << 1) ^ ((rem >> 11) * 0x1F25);
                int vb = ver << 12 | rem;
                for (int i = 0; i < 18; i++)
                {
                    bool bit = ((vb >> i) & 1) != 0;
                    int aa = size - 11 + i % 3, bb = i / 3;
                    Set(m, fn, aa, bb, bit); Set(m, fn, bb, aa, bit);
                }
            }
        }

        static void Finder(bool[,] m, bool[,] fn, int cx, int cy, int size)
        {
            for (int dy = -4; dy <= 4; dy++)
                for (int dx = -4; dx <= 4; dx++)
                {
                    int d = Math.Max(Math.Abs(dx), Math.Abs(dy)), x = cx + dx, y = cy + dy;
                    if (x >= 0 && x < size && y >= 0 && y < size) Set(m, fn, x, y, d != 2 && d != 4);
                }
        }

        static void DrawFormat(bool[,] m, bool[,] fn, int mask, int size)
        {
            int data = (0 << 3) | mask; // M = 00
            int rem = data;
            for (int i = 0; i < 10; i++) rem = (rem << 1) ^ ((rem >> 9) * 0x537);
            int bits = (data << 10 | rem) ^ 0x5412;
            Func<int, bool> b = i => ((bits >> i) & 1) != 0;
            for (int i = 0; i <= 5; i++) Set(m, fn, 8, i, b(i));
            Set(m, fn, 8, 7, b(6)); Set(m, fn, 8, 8, b(7)); Set(m, fn, 7, 8, b(8));
            for (int i = 9; i < 15; i++) Set(m, fn, 14 - i, 8, b(i));
            for (int i = 0; i < 8; i++) Set(m, fn, size - 1 - i, 8, b(i));
            for (int i = 8; i < 15; i++) Set(m, fn, 8, size - 15 + i, b(i));
            Set(m, fn, 8, size - 8, true);
        }

        static void DrawCodewords(bool[,] m, bool[,] fn, byte[] data, int size)
        {
            int i = 0;
            for (int right = size - 1; right >= 1; right -= 2)
            {
                if (right == 6) right = 5;
                for (int vert = 0; vert < size; vert++)
                    for (int j = 0; j < 2; j++)
                    {
                        int x = right - j;
                        bool up = ((right + 1) & 2) == 0;
                        int y = up ? size - 1 - vert : vert;
                        if (!fn[y, x] && i < data.Length * 8)
                        {
                            m[y, x] = ((data[i >> 3] >> (7 - (i & 7))) & 1) != 0;
                            i++;
                        }
                    }
            }
        }

        static void ApplyMask(bool[,] m, bool[,] fn, int mask, int size)
        {
            for (int y = 0; y < size; y++)
                for (int x = 0; x < size; x++)
                {
                    if (fn[y, x]) continue;
                    bool inv;
                    switch (mask)
                    {
                        case 0: inv = (x + y) % 2 == 0; break;
                        case 1: inv = y % 2 == 0; break;
                        case 2: inv = x % 3 == 0; break;
                        case 3: inv = (x + y) % 3 == 0; break;
                        case 4: inv = (x / 3 + y / 2) % 2 == 0; break;
                        case 5: inv = x * y % 2 + x * y % 3 == 0; break;
                        case 6: inv = (x * y % 2 + x * y % 3) % 2 == 0; break;
                        default: inv = ((x + y) % 2 + x * y % 3) % 2 == 0; break;
                    }
                    if (inv) m[y, x] = !m[y, x];
                }
        }

        static long Penalty(bool[,] m, int size)
        {
            long p = 0; int dark = 0;
            for (int pass = 0; pass < 2; pass++)
                for (int a = 0; a < size; a++)
                {
                    int run = 1;
                    for (int b = 1; b < size; b++)
                    {
                        bool c = pass == 0 ? m[a, b] : m[b, a], prev = pass == 0 ? m[a, b - 1] : m[b - 1, a];
                        if (c == prev) { run++; if (run == 5) p += 3; else if (run > 5) p++; }
                        else run = 1;
                    }
                    // คล้ายเป้า 1:1:3:1:1
                    for (int b = 0; b + 10 < size; b++)
                    {
                        bool match1 = true, match2 = true;
                        bool[] pat = { true, false, true, true, true, false, true, false, false, false, false };
                        for (int k = 0; k < 11; k++)
                        {
                            bool c = pass == 0 ? m[a, b + k] : m[b + k, a];
                            if (c != pat[k]) match1 = false;
                            if (c != pat[10 - k]) match2 = false;
                        }
                        if (match1) p += 40; if (match2) p += 40;
                    }
                }
            for (int y = 0; y < size - 1; y++)
                for (int x = 0; x < size - 1; x++)
                {
                    bool c = m[y, x];
                    if (c == m[y, x + 1] && c == m[y + 1, x] && c == m[y + 1, x + 1]) p += 3;
                }
            for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) if (m[y, x]) dark++;
            int total = size * size;
            int k2 = (Math.Abs(dark * 20 - total * 10) + total - 1) / total - 1;
            if (k2 > 0) p += k2 * 10;
            return p;
        }

        static byte Mul(byte x, byte y)
        {
            int z = 0;
            for (int i = 7; i >= 0; i--) { z = (z << 1) ^ ((z >> 7) * 0x11D); z ^= ((y >> i) & 1) * x; }
            return (byte)z;
        }
        static byte[] RsDivisor(int degree)
        {
            byte[] r = new byte[degree]; r[degree - 1] = 1; byte root = 1;
            for (int i = 0; i < degree; i++)
            {
                for (int j = 0; j < r.Length; j++) { r[j] = Mul(r[j], root); if (j + 1 < r.Length) r[j] ^= r[j + 1]; }
                root = Mul(root, 0x02);
            }
            return r;
        }
        static byte[] RsRemainder(byte[] data, byte[] div)
        {
            byte[] r = new byte[div.Length];
            foreach (byte b in data)
            {
                byte f = (byte)(b ^ r[0]);
                Array.Copy(r, 1, r, 0, r.Length - 1); r[r.Length - 1] = 0;
                for (int i = 0; i < r.Length; i++) r[i] ^= Mul(div[i], f);
            }
            return r;
        }
    }
}
