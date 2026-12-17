"""Build an offline, self-contained Universal Agent provider guide.

    python -m pip install --target build/guide-lib markdown-it-py==4.0.0
    python tools/generate-provider-guide.py
"""
from html import escape
from pathlib import Path
from urllib.parse import unquote, urlsplit
import re
import sys

sys.dont_write_bytecode = True
BUILD = Path(__file__).resolve().parent.parent / "build"
ROOT = BUILD.parent
sys.path.insert(0, str(BUILD / "guide-lib"))
from markdown_it import MarkdownIt  # noqa: E402

VERSION = "0.2.1"
OUT = ROOT / "outputs" / f"UniversalAgent-{VERSION}-provider-guide.html"
AUDIT = ROOT / "docs" / f"provider-audit-{VERSION}.md"
DETAILS = ROOT / "docs" / "providers"
md = MarkdownIt("commonmark", {"html": False}).enable(["table", "strikethrough"])
sources = ([AUDIT] if AUDIT.is_file() else []) + sorted(DETAILS.glob("*.md"))
if not sources:
    raise SystemExit("No Markdown sources found.")
if len(sources) < 5 or not AUDIT.is_file():
    print("Preview build: waiting for the audit or remaining provider chapters.")
ids = {path: "overview" if path == AUDIT else path.stem for path in sources}
docs = {}
headings = {}
anchors = {}
refs = set()


def slug(text):
    return re.sub(r"\s+", "-", re.sub(r"[^\w\s-]", "", text.lower()).strip())


# Collect anchors before rendering so that forward references work.
for path in sources:
    tokens = md.parse(path.read_text(encoding="utf-8-sig"))
    docs[path] = tokens
    headings[path] = []
    for i, block in enumerate(tokens):
        if block.type != "heading_open":
            continue
        inline = tokens[i + 1]
        title = "".join(node.content for node in inline.children or []).strip() or inline.content
        order = len(headings[path])
        anchor = ids[path] if not order else f"{ids[path]}-{order}"
        block.attrSet("id", anchor)
        headings[path].append((int(block.tag[1:]), anchor, title))
        anchors.setdefault((path, slug(title)), anchor)
        # The document's top-level heading belongs to the cover.
        tag = "h" + str(min(6, int(block.tag[1:]) + 1))
        block.tag = tokens[i + 2].tag = tag
    if not headings[path]:
        raise ValueError(f"Expected an H1 title in {path.name}")


def resolve_link(path, target):
    link = urlsplit(target)
    if link.scheme in ("http", "https") and link.netloc:
        refs.add(target)
        return target
    if link.scheme or link.netloc:
        return None
    dest = (path.parent / unquote(link.path)).resolve() if link.path else path
    if dest not in ids:
        return None
    return "#" + anchors.get((dest, slug(unquote(link.fragment))), ids[dest])


def render(path):
    tokens = docs[path]
    for block in tokens:
        if block.type != "inline":
            continue
        children = block.children or []
        for i, item in enumerate(children):
            if item.type == "image":
                # Never fetch remote images when an offline copy is opened.
                item.type, item.tag = "text", ""
            if item.type != "link_open":
                continue
            original = item.attrGet("href")
            dest = resolve_link(path, original)
            if not dest:
                # A source-only link must not become a dangling file:// reference.
                item.tag, item.attrs = "span", {"title": original}
                next(t for t in children[i + 1:] if t.type == "link_close").tag = "span"
                print(f"Source-only link in {path.name}: {original}")
                continue
            item.attrSet("href", dest)
            if not dest.startswith("#"):
                item.attrSet("target", "_blank")
                item.attrSet("rel", "noopener noreferrer")
    html = md.renderer.render(tokens, md.options, {})
    wrapper = '<div class="grid" tabindex="0" role="region" aria-label="表格，内容较宽时可横向滑动">'
    html = html.replace("<table>", wrapper + "<table>").replace("</table>", "</table></div>")
    return '<article>' + html + '</article>'


def navigation(path):
    _, anchor, title = headings[path][0]
    items = [f'<a class="chapter" href="#{anchor}">{escape(title)}</a>']
    if len(headings[path]) > 1:
        items.extend(f'<a href="#{ident}">{escape(label)}</a>'
                     for level, ident, label in headings[path][1:] if level == 2)
    return '<div class="group">' + "".join(items) + '</div>'


PAGE = """<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
<meta name="referrer" content="no-referrer">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; base-uri 'none'; form-action 'none'">
<title>Universal Agent · 服务商接入指南 0.2.1</title>
<style>
*{box-sizing:border-box}
:root{--ink:#192d32;--dim:#53686c;--accent:#006653;--wash:#e5f3ed;--line:#dce6e3;--header:74px;--measure:1320px}
html{scroll-padding-top:calc(var(--header) + 22px);-webkit-text-size-adjust:100%}
body{margin:0;background:#f7f9f8;color:var(--ink);font:16px/1.86 system-ui,-apple-system,"Segoe UI","PingFang SC","Microsoft YaHei",sans-serif}
a{color:var(--accent);text-decoration-thickness:1px;text-underline-offset:3px;text-decoration-color:#72ad9d;overflow-wrap:anywhere}
a:hover{text-decoration-color:currentColor}
:focus-visible{outline:3px solid #249980;outline-offset:2px}
header{position:sticky;top:0;z-index:3;background:#fff;border-bottom:1px solid var(--line)}
.bar,.layout{max-width:var(--measure);margin:auto;padding-inline:clamp(16px,3.4vw,45px)}
.bar{min-height:var(--header);display:flex;align-items:center;gap:32px;justify-content:space-between}
.brand{display:flex;align-items:center;gap:10px;color:var(--ink);text-decoration:none;letter-spacing:-.025em;font-weight:730;font-size:19px}
.brand svg{height:33px;width:33px}
.brand span{font-size:12px;font-weight:580;color:var(--accent);background:var(--wash);border-radius:5px;padding:1px 7px;letter-spacing:.02em}
.search{display:flex;align-items:center;max-width:550px;width:53%;gap:5px;padding:4px 6px 4px 13px;border-radius:10px;border:1px solid #cadad6;background:#f8fbfa}
.search:focus-within{border-color:#268770;box-shadow:0 0 0 3px #dff3eb}
.search svg{width:18px;height:18px;stroke:var(--dim);stroke-width:1.9;fill:none;flex-shrink:0}
input,button{font:inherit;background:none;color:inherit;border:0}
input{min-width:0;flex:1;font-size:16px;margin:0 3px;padding:0;line-height:2}
input:focus-visible{outline:none}
button{cursor:pointer;display:grid;place-items:center;line-height:1;width:34px;height:32px;border-radius:6px}
button:not(:disabled):hover{background:var(--wash)}
button:disabled{opacity:.36;cursor:default}
output{font-size:13px;font-variant-numeric:tabular-nums;color:var(--dim);white-space:nowrap}
.layout{display:grid;grid-template-columns:minmax(230px,268px) minmax(0,1fr);gap:clamp(24px,4vw,64px);align-items:start}
aside{position:sticky;top:calc(var(--header) + 1px);overflow-y:auto;max-height:calc(100vh - var(--header) - 1px);padding:32px 8px 50px 0;scrollbar-width:thin}
summary{font-size:14px;color:var(--dim);cursor:pointer;margin:0 0 14px 11px;font-weight:600}
.group{padding-bottom:15px;margin-bottom:14px;border-bottom:1px solid var(--line)}
nav a{display:block;color:var(--dim);line-height:1.5;font-size:14px;text-decoration:none;padding:6px 8px 6px 22px;border-radius:7px}
nav .chapter{font-size:15px;font-weight:680;padding-left:10px;color:var(--ink)}
nav a:hover,nav a[aria-current]{background:var(--wash);color:var(--accent)}
main{min-width:0;background:white;border-left:1px solid var(--line);border-right:1px solid var(--line);padding:clamp(20px,3.5vw,50px);overflow-wrap:anywhere}
.cover{margin-bottom:32px}
h1,h2,h3,h4,h5,h6{line-height:1.42;margin:0;color:#122f34;letter-spacing:-.02em;text-wrap:pretty}
h1{font-size:clamp(30px,3.6vw,44px);font-weight:780}
.cover p,footer{color:var(--dim);font-size:14px;margin:10px 0 0}
article{border-top:2px solid #a6c4ba;padding:30px 0 48px}
h2{font-size:clamp(24px,2.6vw,31px);font-weight:740}
h3{margin-top:42px;border-bottom:1px solid var(--line);padding-bottom:9px;font-size:clamp(21px,2.3vw,25px);color:var(--accent)}
h4,h5,h6{margin-top:26px;font-size:18px}
p,ul,ol,blockquote,pre{margin:14px 0}
li+li{margin-top:9px}
ul,ol{padding-left:1.4em}
li::marker{color:var(--accent);font-weight:650}
blockquote{padding:2px 18px;border-left:3px solid #52a78b;background:#f2f9f6}
code{border-radius:4px;padding:.09em .3em;color:#0f514b;background:#edf5f4;font: .9em/1.58 "Cascadia Mono",Consolas,ui-monospace,monospace;overflow-wrap:anywhere}
pre{overflow:auto;background:#122f34;color:#edf7f4;padding:16px 20px;border-radius:10px}
pre code{background:transparent;color:inherit;padding:0}
.grid{min-width:0;max-width:100%;overflow-x:auto;border:1px solid var(--line);border-radius:10px;margin:20px 0;overscroll-behavior-inline:contain}
table{width:100%;border-collapse:collapse;font-size:14.5px;line-height:1.72;text-align:left;min-width:560px}
th,td{vertical-align:top;min-width:132px;padding:12px 14px;border-bottom:1px solid var(--line);overflow-wrap:break-word}
th{font-weight:680;background:#e9f4f0;color:#17483f;white-space:nowrap}
td:not(:first-child){min-width:165px}
td code{overflow-wrap:anywhere}
tr:nth-child(even){background:#f9fbfa}
tbody tr:last-child td{border-bottom:0}
tbody tr:hover{background:#f1f9f5}
mark{background:#fff1a3;color:inherit;border-radius:2px}
mark.hit{color:#172b2f;background:#ffbc4b;outline:2px solid #ffbc4b}
footer{padding:18px 0 4px;border-top:1px solid var(--line);display:flex;justify-content:space-between}
@media(min-width:901px){summary{pointer-events:none;list-style:none}summary::-webkit-details-marker{display:none}details:not([open]) nav{display:block}}
@media(max-width:900px){
 :root{--header:56px}
 .bar{gap:14px}
 .brand{font-size:16px}
 .brand svg{width:26px;height:26px}
 .layout{display:block;padding:0}
 main{border:0}
 aside{border-bottom:1px solid var(--line);padding:0;background:#f6faf8;max-height:none;position:static}
 summary{padding:11px 20px;margin:0}
 nav{max-height:54vh;overflow:auto;padding:0 18px 12px}
 .with-script aside{position:sticky;top:var(--header);z-index:2}
 html{scroll-padding-top:calc(var(--header) + 62px)}
 h3{margin-top:32px}
 article{padding:24px 0 36px}
}
@media(max-width:660px){
 :root{--header:100px}
 .bar{display:block;padding-block:8px}
 .search{width:100%;max-width:none;margin-top:7px}
 .brand{font-size:16px}
 button{width:36px}
 .cover{margin-bottom:22px}
 main{padding-inline:18px}
 .cover p{font-size:13px}
 body{line-height:1.8}
 .grid{margin:16px 0}
}
@media print{
 body,main{background:#fff;font-size:10pt}
 .layout,main{display:block;margin:0;border:0;padding:0}
 header,aside,footer{display:none}
 article+article{break-before:page}
 .grid,pre{overflow:visible}
 pre{white-space:pre-wrap}
 table,th,td,td:not(:first-child){min-width:0;font-size:8pt;white-space:normal;padding:4px}
 tr,h2,h3,h4{break-inside:avoid}
 h2,h3,h4{break-after:avoid}
 a{color:inherit}
 mark,mark.hit{background:transparent;outline:none}
}
</style>
</head>
<body id="top">
<header>
<div class="bar">
 <a class="brand" href="#top" aria-label="Universal Agent 返回顶部">
 <svg viewBox="0 0 32 32" aria-hidden="true"><rect width="32" height="32" rx="9" fill="#006653"/><path d="M8 9v8a8 8 0 0 0 16 0V9" fill="none" stroke="white" stroke-width="3" stroke-linecap="round"/><circle cx="16" cy="12" r="3" fill="#adf4c2"/></svg>
 Universal Agent <span>0.2.1</span></a>
 <div role="search" class="search">
  <svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="10" cy="10" r="7"/><path d="m15 15 6 6"/></svg>
  <input id="search" type="search" autocomplete="off" spellcheck="false" aria-label="搜索全文" placeholder="查找厂商、模型或参数" title="按 / 搜索，Enter 切换结果，Esc 清除">
  <output id="count" for="search" aria-live="polite"></output>
  <button type="button" id="prev" aria-label="上一处" title="上一处 · Shift + Enter" disabled><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M5 15l7-7 7 7"/></svg></button>
  <button type="button" id="next" aria-label="下一处" title="下一处 · Enter" disabled><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M5 9l7 7 7-7"/></svg></button>
 </div>
</div>
</header>
<div class="layout">
<aside>
 <details open id="menu"><summary>章节目录</summary><nav aria-label="章节目录">@@TOC@@</nav></details>
</aside>
<main>
<div class="cover">
 <h1>服务商接入指南</h1>
 <p>@@CHAPTERS@@ 个章节 · @@SOURCES@@ 条参考链接 · 正文可离线查阅，打开外部资料需要联网。</p>
 <noscript>可用浏览器的“在页面中查找”搜索本页。</noscript>
</div>
<section id="text" aria-label="接入文档">@@BODY@@</section>
<footer><span>Universal Agent · 0.2.1</span><a href="#top">返回顶部 ↑</a></footer>
</main>
</div>
<script>
"use strict";
const one = selector => document.querySelector(selector);
const menu = one('#menu'), narrow = matchMedia('(max-width:900px)');
const field = one('#search'), content = one('#text'), count = one('#count');
const prev = one('#prev'), next = one('#next');
const links = Array.from(document.querySelectorAll('nav a'));
const targets = links.map(a => document.getElementById(a.hash.slice(1)));
let hits = [], index = -1, deferred, active, pending = false;
document.documentElement.classList.add('with-script');
function measure() {
  const h = document.querySelector('header').offsetHeight;
  document.documentElement.style.setProperty('--header', h + 'px');
}
function adapt() {
  menu.open = !narrow.matches;
  measure();
}
adapt();
window.addEventListener('resize', measure);
if (narrow.addEventListener) narrow.addEventListener('change', adapt);
else narrow.addListener(adapt);
function closeMenu() { if (narrow.matches) menu.open = false; }
document.addEventListener('click', e => {
  if (e.target.closest('a[href^="#"]') || !menu.contains(e.target)) closeMenu();
});
function updateActive() {
  pending = false;
  const top = document.querySelector('header').offsetHeight + 88;
  let i = targets.length - 1;
  while (i > 0 && targets[i].getBoundingClientRect().top > top) i--;
  if (links[i] === active) return;
  if (active) active.removeAttribute('aria-current');
  active = links[i];
  active.setAttribute('aria-current','location');
  if (!narrow.matches) {
    const aside = menu.parentElement;
    const item = active.getBoundingClientRect(), box = aside.getBoundingClientRect();
    if (item.top < box.top || item.bottom > box.bottom) {
      aside.scrollTop += item.top - box.top - 60;
    }
  }
}
updateActive();
window.addEventListener('scroll', () => {
  if (!pending) {pending = true; requestAnimationFrame(updateActive);}
}, {passive:true});

function move(to) {
  if (!hits.length) return;
  closeMenu();
  if (index >= 0) hits[index].classList.remove('hit');
  index = (to + hits.length) % hits.length;
  hits[index].classList.add('hit');
  count.textContent = (index + 1) + ' / ' + hits.length;
  hits[index].scrollIntoView({block:'center',inline:'nearest'});
}
function search() {
  clearTimeout(deferred);
  deferred = null;
  const query = field.value.trim();
  const parents = new Set();
  for (const mark of hits) {
    parents.add(mark.parentNode);
    mark.replaceWith(document.createTextNode(mark.textContent));
  }
  for (const p of parents) p.normalize();
  hits = [];
  index = -1;
  count.textContent = '';
  prev.disabled = next.disabled = true;
  if (!query) return;
  const walker = document.createTreeWalker(content, NodeFilter.SHOW_TEXT);
  const nodes = [];
  const needle = query.toLowerCase();
  while (walker.nextNode()) {
    if (walker.currentNode.data.toLowerCase().includes(needle)) nodes.push(walker.currentNode);
  }
  for (const node of nodes) {
    const source = node.data, folded = source.toLowerCase();
    let from = 0, at;
    const chunk = document.createDocumentFragment();
    while ((at = folded.indexOf(needle, from)) !== -1) {
      chunk.append(source.slice(from, at));
      const match = document.createElement('mark');
      match.textContent = source.slice(at, at + needle.length);
      hits.push(match);
      chunk.append(match);
      from = at + needle.length;
    }
    chunk.append(source.slice(from));
    node.replaceWith(chunk);
  }
  if (!hits.length) {count.textContent = '无结果'; return;}
  prev.disabled = next.disabled = false;
  move(0);
}
field.addEventListener('input', event => {
  clearTimeout(deferred);
  if (!event.isComposing) deferred = setTimeout(search, 140);
});
field.addEventListener('compositionend', () => {
  clearTimeout(deferred);
  deferred = setTimeout(search, 140);
});
prev.addEventListener('click', () => deferred ? search() : move(index - 1));
next.addEventListener('click', () => deferred ? search() : move(index + 1));
document.addEventListener('keydown', event => {
  if (event.isComposing || event.keyCode === 229) return;
  if ((event.key === '/' && event.target !== field) || ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k')) {
    event.preventDefault();
    closeMenu();
    field.focus();
    field.select();
  } else if (event.key === 'Escape') {
    field.value = '';
    search();
    field.blur();
    closeMenu();
  } else if (event.key === 'Enter' && event.target === field) {
    event.preventDefault();
    if (deferred) search();
    else move(index + (event.shiftKey ? -1 : 1));
  }
});
</script>
</body>
</html>
"""

body = "\n".join(map(render, sources))
page = (PAGE.replace("@@TOC@@", "\n".join(map(navigation, sources)))
            .replace("@@CHAPTERS@@", str(len(sources)))
            .replace("@@SOURCES@@", str(len(refs)))
            .replace("@@BODY@@", body))
OUT.parent.mkdir(exist_ok=True)
OUT.write_text(page, encoding="utf-8", newline="\n")
print(f"{OUT.name}: {len(sources)} chapters, {len(refs)} links, {body.count('<table>')} tables, {OUT.stat().st_size:,} bytes")
