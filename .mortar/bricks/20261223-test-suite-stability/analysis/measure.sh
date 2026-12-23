#!/bin/zsh
# usage: MEASURE_OUT=<dir> [MEASURE_DIR=<checkout>] measure.sh <label> [extra system properties, joined by @@]
S=${MEASURE_OUT:?}
cd "${MEASURE_DIR:-.}"
( time ./gradlew --no-daemon test --no-build-cache --continue --init-script .mortar/bricks/20261223-test-suite-stability/analysis/measure.gradle -Pkotlin.compiler.execution.strategy=in-process "-Dorg.gradle.jvmargs=-Xmx3g -Dfile.encoding=UTF-8 -Djava.io.tmpdir=$TMPDIR" "-Pdiag.sys=logging.level.org.springframework.test.context.cache=DEBUG@@java.io.tmpdir=$TMPDIR@@$2" -Pdiag.gc=$S/gc-$1.log ) > $S/$1.log 2>&1
grep -rhoE 'url=jdbc:h2:mem:[^ ;]+' build/test-results/test/*.xml | sort -u | wc -l | sed 's/^/distinct H2 databases: /'
python3 - $1 <<'P'
import glob,re,sys,xml.etree.ElementTree as E,collections
t=f=0;m=[];c=collections.Counter()
for p in glob.glob('build/test-results/test/*.xml'):
    s=open(p,errors='ignore').read()
    try: r=E.fromstring(s)
    except Exception: print('bad',p); continue
    n=int(r.get('failures'))+int(r.get('errors')); t+=int(r.get('tests'));f+=n
    if n: print(' fail',r.get('name'),n)
    m+=[tuple(map(int,x)) for x in re.findall(r'size = (\d+), maxSize = (\d+)[^\]]*?missCount = (\d+)',s)]
    for x in set(re.findall(r'Caused by: ([^\n]{0,160})',s)): c[x]+=1
print('tests',t,'fail',f,'max size',max((x[0] for x in m),default=None),'contexts created',max((x[2] for x in m),default=None))
if f:
    for k,v in c.most_common(5): print(v,k)
g=open(__import__('os').environ['MEASURE_OUT']+f'/gc-{sys.argv[1]}.log').read()
full=re.findall(r'Pause Full.*?(\d+)M->(\d+)M\((\d+)M\) ([\d.]+)ms',g); al=re.findall(r'Pause.*?(\d+)M->(\d+)M\((\d+)M\) ([\d.]+)ms',g)
print('gc pauses',len(al),'full',len(full),'peak live after gc',max(int(x[1]) for x in al),'last',al[-1],'total pause s',round(sum(float(x[3]) for x in al)/1000,1))
P
tail -2 $S/$1.log
