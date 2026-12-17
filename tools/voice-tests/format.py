from pathlib import Path
import numpy as np, wave, csv
from collections import OrderedDict
raw=Path("raw")
rng=np.random.default_rng(20261213)
prompts=OrderedDict()
params=[]
controls={}
def read(p):
    with wave.open(str(p), "rb") as f:
        assert f.getnchannels()==1 and f.getsampwidth()==2 and f.getframerate()==16000 and f.getcomptype()=="NONE"
        return np.frombuffer(f.readframes(f.getnframes()),dtype="<i2").astype(float)
def write(name, x):
    y=np.rint(np.clip(x,-32767,32767)).astype("<i2")
    with wave.open(name, "wb") as f:
        f.setparams((1,2,16000,0,"NONE","not compressed"))
        f.writeframes(y.tobytes())
    z=read(Path(name))
    assert np.array_equal(y,z)
    params.append([name, f"{len(y)/16000:.3f}", int(abs(z).max()), f"{np.sqrt(np.mean(z*z)):.2f}"])
for line in (raw/"prompts.tsv").read_text(encoding="utf-8-sig").splitlines():
    name,text=line.split("\t")
    x=read(raw/name)
    idx=np.where(abs(x)>100)[0]
    assert idx.size and idx[-1]-idx[0]>0.4*16000 and np.sqrt((x*x).mean())>500
    x=x*(0.78*32767)/abs(x).max()
    p0=max(0, int(0.25*16000)-idx[0])
    p1=max(0, int(0.70*16000)-(len(x)-idx[-1]-1))
    y=np.pad(x,(p0,p1))
    write(name, y); prompts[name]=text
    if name[:2] in {"01","02","03","04","05"} and name.count("_")==1:
        active=x[idx[0]:idx[-1]+1]
        noise=rng.normal(0,np.sqrt((active*active).mean())/(10.0**(20/20)), y.shape)
        extra=name[:-4]+"_snr20.wav"
        write(extra, y+noise); prompts[extra]=text
controls["control_silence.wav"]=""; controls["control_noise.wav"]=""
write("control_silence.wav",np.zeros(4*16000))
write("control_noise.wav",rng.normal(0,110,4*16000))
for name,rows in [("reference.tsv",sorted(prompts.items())),("controls.tsv",controls.items()),("metadata.tsv",[['file','seconds','peak','rms']]+params)]:
    with open(name,"w",encoding="utf-8",newline="") as f:csv.writer(f,delimiter="\t",lineterminator="\n").writerows(rows)
print(len(prompts),"prompts",len(controls),"noise controls")
for row in params[::4]:print(*row)
