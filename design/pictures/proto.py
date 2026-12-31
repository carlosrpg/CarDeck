# Puts the app's present rail, app headers and editor bar into a copy of the prototype.
# Then shoot.py takes the pictures with Chrome, and webp.py (needs Pillow) writes them to docs/img. All work is in design/pictures/out.
import os,re,shutil
HERE=os.path.dirname(os.path.abspath(__file__)); S=HERE+'/out/proto/project/'
shutil.rmtree(HERE+'/out/proto',ignore_errors=True); shutil.copytree(HERE+'/../project',S); shutil.copy(HERE+'/../preview.html',HERE+'/out/proto/')
p=S+'Main.dc.html'; s=open(p,encoding='utf-8').read()
def r(a,b):
    global s
    assert s.count(a)==1,(s.count(a),a[:70]); s=s.replace(a,b)
r("railItems: [...FIXED.map((f, i) => ({ name: f[0], d: f[1], go: fixed[i], c: on('k fx', [!st.page && !st.app && !st.edit, false, st.page === 'apps', st.page === 'open', st.page === 'set'][i]) })), ...st.quick.map((q) => { const a = act(q); return { name: a.name, d: a.d, go: a.go, c: on('k', a.on) }; })],",
"railItems: (() => { const f = FIXED.map((f, i) => ({ name: f[0], d: f[1], go: fixed[i], c: on('k fx', [false, false, st.page === 'apps', st.page === 'open', st.page === 'set'][i]) })); return [f[2], f[3], ...st.quick.map((q) => { const a = act(q); return { name: a.name, d: a.d, go: a.go, c: on('k', a.on) }; }), f[4]]; })(),")
r("title, app: A[0]","title, full: full || zoomed === id, app: A[0]")
m=re.search(r'<button class="tab".*?</button>\n',s)
r(m[0],'''<div class="head"><sc-if value="{{w.full}}"><button class="bk"><svg class="ic" viewBox="0 0 24 24" aria-hidden="true"><path d="M10 6l-6 6 6 6M4 12h16"></path></svg>Voltar ao layout</button></sc-if><svg class="ic" viewBox="0 0 24 24" aria-hidden="true"><path d="{{w.d}}"></path></svg><b>{{w.app}}</b><svg class="ic sm" viewBox="0 0 24 24" aria-hidden="true"><path d="M6 9l6 6 6-6"></path></svg></div>
''')
r('<div class="stat"><b>','<div class="stat"><svg class="ic" viewBox="0 0 24 24" aria-hidden="true"><path d="M4 5h16v14H4zM9.5 5v14"></path></svg><b>')
m=re.search(r'<nav class="dock edb".*?</nav>',s)
ic=lambda d:f'<svg class="ic" viewBox="0 0 24 24" aria-hidden="true"><path d="{d}"></path></svg>'
r(m[0],'<nav class="dock edb"><button class="k wide">Cancelar</button><button class="k wide">'+ic('M12 5v14M5 12h14')+'Card</button><button class="k sq">'+ic('M9 7L4 12l5 5M4 12h11a5 5 0 0 1 0 10')+'</button><button class="k sq">'+ic('M4 9h16v10H4zM8 5h8')+'</button><p>Arraste um card para mover; solte sobre outro para trocar. O canto muda o tamanho.</p><button class="k wide on">Salvar</button></nav>')
# The switcher of the app has "close" too.
r('<span>{{w.zoomText}}</span></button></div>','<span>{{w.zoomText}}</span></button><button class="s">'+ic('M6 6l12 12M18 6L6 18')+'<span>Fechar</span></button></div>')
open(p,'w',encoding='utf-8',newline='\n').write(s)
c=S+'launcher.css'; t=open(c,encoding='utf-8').read()
t+='''
.head{position:absolute;left:0;right:0;top:0;height:48px;z-index:2;display:flex;align-items:center;gap:10px;padding:0 18px;background:var(--solid);color:var(--tx);border-bottom:1px solid var(--line);font-size:16px}
.head b{flex:1;font-weight:700;white-space:nowrap}.head .bk{margin-left:-18px;height:48px;padding:0 22px!important;gap:8px;border-radius:0!important;background:var(--ac)!important;color:var(--on)!important;font-weight:700;font-size:16px}
.turn{top:62px!important}.switch{top:56px}.dock .k.sq{width:64px}.dock.edb .k.wide{padding:0 16px!important}.dock.edb p{font-size:15px}
'''
open(c,'w',encoding='utf-8',newline='\n').write(t)
