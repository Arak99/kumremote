UA="Mozilla/5.0 (Linux; Android 14; SM-A736B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36"
g(){ echo "=== $1"; curl -sL -m 20 -A "$UA" -H "Accept-Language: th,en;q=0.8" -w '\n[http %{http_code} size %{size_download} t %{time_total}]\n' "$1" -o /tmp/o > /tmp/c; tail -1 /tmp/c; tr '\n' ' ' < /tmp/o | cut -c1-${2:-900}; echo; }
g "https://www.goldtraders.or.th/api/GoldPrices/Latest?readjson=false"
g "https://api.chnwt.dev/thai-gold-api/latest"
g "https://www.goldtraders.or.th/" 300
g "https://oil-price.bangchak.co.th/ApiOilPrice2/th" 2500
g "https://api.chnwt.dev/thai-oil-api/latest" 1500
g "https://open.er-api.com/v6/latest/USD" 500
g "https://query1.finance.yahoo.com/v8/finance/chart/%5ESET.BK?interval=1d&range=2d" 900
g "https://query1.finance.yahoo.com/v8/finance/chart/GC=F?interval=1d&range=2d" 700
g "https://query1.finance.yahoo.com/v1/finance/search?q=ptt&quotesCount=5&newsCount=0" 700
g "https://api.coingecko.com/api/v3/simple/price?ids=bitcoin,ethereum&vs_currencies=thb,usd&include_24hr_change=true"
g "https://html.duckduckgo.com/html/?q=%E0%B8%A3%E0%B8%B2%E0%B8%84%E0%B8%B2%E0%B8%97%E0%B8%AD%E0%B8%87%E0%B8%A7%E0%B8%B1%E0%B8%99%E0%B8%99%E0%B8%B5%E0%B9%89" 1500; grep -c result__snippet /tmp/o
g "https://lite.duckduckgo.com/lite/?q=iphone+18+price+thailand" 600; grep -c result-snippet /tmp/o
g "https://www.bing.com/search?format=rss&cc=TH&setlang=th&q=%E0%B9%80%E0%B8%A7%E0%B8%A5%E0%B8%B2%E0%B9%80%E0%B8%9B%E0%B8%B4%E0%B8%94%E0%B8%9B%E0%B8%B4%E0%B8%94+%E0%B9%80%E0%B8%8B%E0%B9%87%E0%B8%99%E0%B8%97%E0%B8%A3%E0%B8%B1%E0%B8%A5%E0%B9%80%E0%B8%A7%E0%B8%B4%E0%B8%A5%E0%B8%94%E0%B9%8C" 3000
g "https://www.bing.com/search?format=rss&q=iphone+18+price+thailand" 2500
