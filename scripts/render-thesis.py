from pathlib import Path
import html, re, json, base64
ROOT=Path(__file__).resolve().parents[1]
DOC=ROOT/'docs'
FIG=DOC/'figures'
def put(path,text): path.write_text(text.strip()+'\n',encoding='utf-8')

# A compact Markdown renderer for a dependency-free, offline printable thesis.
def inline(x):
    x=html.escape(x)
    x=re.sub(r'`([^`]+)`',r'<code>\1</code>',x)
    x=re.sub(r'\*\*([^*]+)\*\*',r'<strong>\1</strong>',x)
    x=re.sub(r'\[([^\]]+)\]\(([^)]+)\)',r'<a href="\2">\1</a>',x)
    x=re.sub(r'(https://[^\s<>]+?)(?=[。\s]|$)',r'<a href="\1">\1</a>',x)
    return x

def render_md(src):
    lines=src.splitlines(); out=[]; i=0; headings=[]
    while i<len(lines):
        line=lines[i]
        if not line.strip(): i+=1;continue
        if line.startswith('```'):
            code=[];i+=1
            while i<len(lines) and not lines[i].startswith('```'):code.append(lines[i]);i+=1
            out.append('<pre><code>'+html.escape('\n'.join(code))+'</code></pre>');i+=1;continue
        m=re.match(r'^(#{1,6}) (.*)',line)
        if m:
            level=len(m[1]); title=m[2]; ident='sec-'+str(len(headings));headings.append((level,title,ident));out.append(f'<h{level} id="{ident}">{inline(title)}</h{level}>');i+=1;continue
        m=re.match(r'!\[(.*?)\]\((.*?)\)',line)
        if m:
            file=DOC/m[2]
            if file.suffix.lower()=='.svg': visual=file.read_text(encoding='utf-8')
            else:
                mime={'.png':'image/png','.jpg':'image/jpeg','.jpeg':'image/jpeg'}.get(file.suffix.lower(),'image/png')
                visual='<img alt="'+html.escape(m[1])+'" src="data:'+mime+';base64,'+base64.b64encode(file.read_bytes()).decode('ascii')+'">'
            out.append('<figure>'+visual+'<figcaption>'+html.escape(m[1])+'</figcaption></figure>');i+=1;continue
        if line.startswith('|'):
            rows=[]
            while i<len(lines) and lines[i].startswith('|'):
                cells=[c.strip() for c in lines[i].strip().strip('|').split('|')]
                if not all(re.fullmatch(r'[:\- ]+',c) for c in cells):rows.append(cells)
                i+=1
            out.append('<table><thead><tr>'+''.join('<th>'+inline(c)+'</th>' for c in rows[0])+'</tr></thead><tbody>'+''.join('<tr>'+''.join('<td>'+inline(c)+'</td>' for c in row)+'</tr>' for row in rows[1:])+'</tbody></table>');continue
        if line.startswith('> '):out.append('<aside>'+inline(line[2:])+'</aside>');i+=1;continue
        if re.match(r'^\d+\. ',line):
            items=[]
            while i<len(lines) and re.match(r'^\d+\. ',lines[i]):items.append(re.sub(r'^\d+\. ','',lines[i]));i+=1
            out.append('<ol>'+''.join('<li>'+inline(v)+'</li>' for v in items)+'</ol>');continue
        out.append('<p>'+inline(line)+'</p>');i+=1
    return '\n'.join(out),headings

src=(DOC/'毕业论文初稿.md').read_text(encoding='utf-8')
body,heads=render_md(src)
toc='<nav><h2>目录</h2><ol>'+''.join(f'<li><a href="#{id}">{html.escape(t)}</a></li>' for level,t,id in heads if level==2)+'</ol></nav>'
pos=body.find('<h2')
body=body[:pos]+toc+body[pos:]
css='''@page{size:A4;margin:22mm 20mm 20mm}*{box-sizing:border-box}html{scroll-behavior:smooth}body{margin:0;background:#eef2f2;color:#202d33;font:16px/1.95 "Microsoft YaHei","Noto Sans CJK SC",sans-serif}main{max-width:920px;margin:32px auto;background:#fff;padding:64px 76px;box-shadow:0 8px 38px #223b4612}h1{font-size:34px;line-height:1.6;color:#163f42;margin:55px 0 35px}h2{font-size:26px;line-height:1.5;border-bottom:2px solid #205c59;padding-bottom:12px;margin:60px 0 26px;color:#163f42}h3{font-size:20px;margin:35px 0 16px}p{text-align:justify;margin:0 0 17px}aside{padding:18px 22px;background:#eef6f4;border-left:4px solid #2f7770;font-size:14px;margin:28px 0}nav{background:#f7faf9;padding:20px 26px;margin:44px 0}nav h2{margin-top:0}nav a{text-decoration:none;color:#315b58}table{border-collapse:collapse;width:100%;font-size:13px;line-height:1.65;margin:24px 0;table-layout:fixed}th,td{border:1px solid #cad8d8;padding:9px 10px;text-align:left;overflow-wrap:anywhere}th{background:#eaf2f1}tr:nth-child(even){background:#fafcfc}code{font-family:Consolas,monospace;font-size:.9em;color:#315451}pre{white-space:pre-wrap;overflow-wrap:anywhere;background:#f4f6f7;padding:20px;font:13px/1.8 Consolas,monospace;border-radius:8px}figure{margin:30px 0;break-inside:avoid}figure svg,figure img{width:100%;height:auto}figcaption{text-align:center;font-size:13px;color:#586c71;margin-top:10px}a{color:#205f66;overflow-wrap:anywhere}li{margin-bottom:8px}.toolbar{position:fixed;right:20px;bottom:20px}.toolbar button{background:#205b57;color:white;border:0;padding:13px 20px;border-radius:24px;cursor:pointer}@media print{body{background:white;font-size:10.5pt;line-height:1.9}main{max-width:none;margin:0;padding:0;box-shadow:none}h1{font-size:24pt;margin-top:45mm}h2{font-size:18pt;break-before:page;margin-top:0}h3{font-size:13pt;break-after:avoid}h2,h3{page-break-after:avoid}p{orphans:3;widows:3}nav{break-before:page;background:white}nav h2{break-before:auto}table{font-size:8.5pt;line-height:1.6}thead{display:table-header-group}tr{break-inside:avoid}figure{break-inside:avoid}figure svg,figure img{max-height:180mm;object-fit:contain}pre{font-size:8pt;break-inside:avoid}a{color:inherit;text-decoration:none}.toolbar{display:none}aside{font-size:9pt}body:after{content:""}}@media(max-width:700px){main{margin:0;padding:28px 22px}h1{font-size:27px}table{font-size:11px}th,td{padding:6px}}'''
put(DOC/'毕业论文初稿.html','<!doctype html><html lang="zh-CN"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>云集商城毕业论文初稿</title><style>'+css+'</style></head><body><main>'+body+'</main><div class="toolbar"><button onclick="window.print()">打印 / 保存 PDF</button></div></body></html>')
print(json.dumps({'thesis_characters':len(src),'chinese_characters':len(re.findall(r'[\u4e00-\u9fff]',src)),'html_bytes':(DOC/'毕业论文初稿.html').stat().st_size,'figures':len(list(FIG.glob('*.svg')))},ensure_ascii=False))
