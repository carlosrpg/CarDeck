import subprocess,sys,threading,functools,http.server,os,tempfile
S=os.path.dirname(os.path.abspath(__file__))+'/out'; D=S+'/proto'
class H(http.server.SimpleHTTPRequestHandler):
    def log_message(self,*a): pass
def main(jobs):
    srv=http.server.ThreadingHTTPServer(('127.0.0.1',0),functools.partial(H,directory=D)); threading.Thread(target=srv.serve_forever,daemon=True).start()
    os.makedirs(S+'/shots',exist_ok=True)
    for name,spec,w,h in jobs:
        subprocess.run([os.environ.get('CHROME','chrome'),'--headless=new','--disable-gpu','--hide-scrollbars','--no-first-run',f'--user-data-dir={S}/chrome',f'--window-size={w},{h}','--virtual-time-budget=9000',f'--screenshot={S}/shots/{name}.png',f'http://127.0.0.1:{srv.server_port}/preview.html?{spec}'],capture_output=True,timeout=90)
        print(name,os.path.exists(f'{S}/shots/{name}.png'))
if __name__=='__main__':
    P=(900,1200); L=(1600,900)
    jobs=[(l,f'aurora.{l}.dark.p',*P) for l in 'duo navegar coluna painel cinema mini'.split()]
    jobs+=[(n,f'aurora.{l}.dark.p.{v}',*P) for n,l,v in [('edit','duo','editor'),('apps','duo','apps'),('switch','duo','troca'),('centre','duo','app'),('open','duo','abertos')]]
    jobs+=[('video','aurora.duo.dark.l.aviso',*L)]
    T=dict(aurora='aurora',chrono='crono',horizon='horizonte',trail='trilha',matrix='matriz',blocks='blocos')
    jobs+=[(f'{k}-{m}',f'{v}.painel.{m}.l',*L) for k,v in T.items() for m in ('dark','light')]
    jobs+=[(l+'-light',f'aurora.{l}.light.p',*P) for l in 'duo navegar coluna painel cinema mini'.split()]
    only=sys.argv[1:]; main([j for j in jobs if not only or j[0] in only])
