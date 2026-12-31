import os
from PIL import Image,ImageDraw,ImageFont
HERE=os.path.dirname(os.path.abspath(__file__)); S=HERE+'/out/shots/'; O=HERE+'/../../docs/img/'
f=ImageFont.truetype('segoeuib.ttf',30)
def save(im,n,size): im.convert('RGB').resize(size,Image.LANCZOS).save(O+n+'.webp',quality=84,method=6)
for l in 'duo navegar coluna painel cinema mini'.split():
    for m in('','-light'): save(Image.open(S+l+m+'.png'),l+m,(540,720))
for n in 'edit apps switch centre'.split(): save(Image.open(S+n+'.png'),n,(540,720))
save(Image.open(S+'video.png'),'video',(800,450))
for k in 'aurora chrono horizon trail matrix blocks'.split():
    for m in('dark','light'): save(Image.open(f'{S}{k}-{m}.png'),f'{k}-{m}',(800,450))
im=Image.open(S+'painel.png').convert('RGB'); d=ImageDraw.Draw(im)
for i,(x,y) in enumerate([(450,26),(108,308),(330,330),(492,1132)],1):
    d.ellipse((x-26,y-26,x+26,y+26),fill='#ffd08a',outline='#03291c',width=3); d.text((x,y),str(i),font=f,fill='#03291c',anchor='mm')
save(im,'parts',(540,720))
o=Image.new('RGB',(1640,1100),'#777')
for i,n in enumerate(['parts','edit','open','apps','painel-light','cinema']): 
    j=Image.open(O+n+'.webp') if os.path.exists(O+n+'.webp') else Image.open(S+n+'.png')
    o.paste(j.convert('RGB').resize((400,533)),((i%4)*410,(i//4)*545))
o.save(S+'sheet.png')
