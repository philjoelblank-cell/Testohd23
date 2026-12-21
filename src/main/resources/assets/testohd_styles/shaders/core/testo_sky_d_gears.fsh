#version 330

#moj_import <minecraft:dynamictransforms.glsl>

// Testo live sky (made by work/sky). ColorModulator = (seconds, -, alpha, -), TextureMat = colours of the pack (deep, main, light), ModelOffset = (seed, variant, -)
#define T ColorModulator.x
#define C0 TextureMat[0].rgb
#define C1 TextureMat[1].rgb
#define C2 TextureMat[2].rgb
#define P ModelOffset

in vec3 skyDir;
out vec4 fragColor;

#define PI 3.14159265
float h1(vec3 p){p=fract(p*vec3(.1031,.1030,.0973));p+=dot(p,p.yxz+33.33);return fract((p.x+p.y)*p.z);}
vec3 h3(vec3 p){return vec3(h1(p),h1(p+17.3),h1(p+41.7));}
float n3(vec3 p){vec3 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);
 return mix(mix(mix(h1(i),h1(i+vec3(1,0,0)),f.x),mix(h1(i+vec3(0,1,0)),h1(i+vec3(1,1,0)),f.x),f.y),
 mix(mix(h1(i+vec3(0,0,1)),h1(i+vec3(1,0,1)),f.x),mix(h1(i+vec3(0,1,1)),h1(i+vec3(1,1,1)),f.x),f.y),f.z);}
float fbm(vec3 p){float s=0.,a=.5;for(int i=0;i<5;i++){s+=a*n3(p);p=p*2.07+vec3(3.1,1.7,5.3);a*=.5;}return s;}
float fb3(vec3 p){float s=0.,a=.55;for(int i=0;i<3;i++){s+=a*n3(p);p=p*2.13+vec3(3.1,1.7,5.3);a*=.5;}return s;}
mat2 rot(float a){float c=cos(a),s=sin(a);return mat2(c,-s,s,c);}
float stars(vec3 d,float n,float t){vec3 p=d*n,i=floor(p),r=h3(i);
 float s=length(p-i-.25-.5*r);float on=step(.86,h1(i+9.1));
 return on*smoothstep(.16*(.4+r.x),.0,s)*(.55+.45*sin(t*(1.+3.*r.y)+r.z*40.));}
/* coordinates of d around a centre direction (tangent plane), z<0 = behind */
vec3 tang(vec3 d,vec3 c){vec3 u=normalize(cross(vec3(0,1,0),c)),v=cross(c,u);float z=dot(d,c);return vec3(vec2(dot(d,u),dot(d,v))/max(z,.001),z);}
/* drifting particle cells around you: N cells around, returns local pos + random */
vec4 cell(vec3 d,float N,vec2 mv,float seed){float az=atan(d.z,d.x)/(2.*PI);float el=asin(clamp(d.y,-1.,1.))/(2.*PI);
 vec2 p=vec2(az,el)*N+mv;vec2 i=floor(p);vec2 w=vec2(mod(i.x,N),i.y);vec3 r=h3(vec3(w,seed));return vec4(p-i-.5,r.xy);}
float caus(vec2 q,float t){vec2 i=floor(q),f=q-i;float a=9.,b=9.;for(int y=-1;y<=1;y++)for(int x=-1;x<=1;x++){vec2 o=vec2(x,y);vec3 r=h3(vec3(i+o,3.));
  float e=length(o+.5+.42*sin(t*.8+6.28*r.xy)-f);if(e<a){b=a;a=e;}else if(e<b)b=e;}return clamp(1.-(b-a)*1.5,0.,1.);}
#define SUN normalize(vec3(-.35,.44,1.))
#define AMB .36

#define V P.y
#define SD P.x
vec3 LI,MI,DE;float DITH;
bool v(float k){return abs(V-k)<.5;}
vec3 dir(float az,float el){return vec3(sin(az)*cos(el),sin(el),cos(az)*cos(el));}
float r1(float k){return h1(vec3(k,SD,3.7));}
float ln(float x,float w){return smoothstep(w,0.,abs(x));}
float ball(vec2 p,float r){return smoothstep(r,r*.94,length(p));}
float seg(vec2 p,vec2 a,vec2 b){vec2 q=p-a,e=b-a;return length(q-e*clamp(dot(q,e)/dot(e,e),0.,1.));}
/* lit world: rgb + alpha */
vec4 world(vec2 p,vec2 l,vec3 a,vec3 b,float s,float spin){float r=length(p);if(r>1.03)return vec4(0.);float z=sqrt(max(0.,1.-r*r));vec3 n=vec3(p,z);
 float tx=fb3(vec3(p.y*4.5+fb3(vec3(p.x*1.4+spin,p.y*2.6,s))*1.9,p.x*.5+spin*.4,s+3.));vec3 c=mix(a,b,smoothstep(.25,.72,tx));float li=max(0.,dot(n,normalize(vec3(l,.45))));
 return vec4(c*(AMB+1.15*li)+b*pow(1.-z,3.)*.55*(.25+li),smoothstep(1.02,.975,r));}
void cover(inout vec3 c,vec4 q){c=mix(c,q.rgb,clamp(q.a,0.,1.));}
vec4 HL;
/* cloud layer: flat base, billowy tops. h = 0..1 through the layer; vec3(SD*3.7,SD*1.3,2.) moves every sky to its own clouds */
float big(vec3 q){return n3(q*vec3(1.05,1.05,.6)+vec3(SD*3.7,SD*1.3,2.))*.60+n3(q*vec3(2.5,2.5,1.5)+vec3(SD*3.7,SD*1.3,2.)+5.)*.40;}
float shape(vec3 p,float h,float t,float cov){vec3 q=vec3(p.x+t*.016,p.z+t*.006,h*1.1);float b=big(q);
 float top=smoothstep(cov-.04,cov+.24,b);return (b-cov)*3.2-max(0.,h-top)*1.9-smoothstep(.10,0.,h)*.5;}
float DET=1.;
float dens(vec3 p,float h,float t,float cov){float s=shape(p,h,t,cov);if(s<-.62)return 0.;vec3 q=vec3(p.x+t*.016,p.z+t*.006,h*1.1);
 float w=1.-abs(n3(q*vec3(5.2,5.2,4.4)+vec3(0.,1.,t*.015))*2.-1.);w=w*.52+(1.-abs(n3(q*vec3(11.5,11.5,9.5)+3.)*2.-1.))*.30+mix(.5,n3(q*vec3(25.,25.,21.)+7.),DET)*.18;
 return clamp((s+(w-.56)*1.35)*2.4,0.,1.);}
vec4 clouds(vec3 d,float t,vec3 sd,vec3 lit,vec3 shade,vec3 rim,float cov,float dith){
 if(d.y<.02)return vec4(0.);DET=smoothstep(.05,.30,d.y);float tr=1.;vec3 c=vec3(0.);float mu=max(0.,dot(d,sd));float sil=pow(mu,9.)*.26+pow(mu,50.)*.40;
 cov+=.13*smoothstep(.22,.75,d.y)+.22*smoothstep(HL.w-.10,HL.w+.03,dot(d,normalize(HL.xyz)));vec3 toSun=normalize(vec3(sd.x*.6,1.,sd.z*.25));float lo=0.;
 for(int i=0;i<16;i++){float h=(float(i)+dith*.95)/16.;vec3 p=d*((1.+h*.85)/(d.y+.10));float a=dens(p,h,t,cov);if(a<.01)continue;
  float o=clamp(shape(p+toSun*.10,min(1.,h+.17),t,cov)*1.5+.35,0.,1.)+clamp(shape(p+toSun*.24,min(1.,h+.40),t,cov)*1.5+.2,0.,1.)*.8;
  float light=exp(-o*1.15)*(.62+.38*h)+.20*h;light=clamp(light*1.15+(1.-a)*.34,0.,1.);
  vec3 cc=mix(shade,lit,smoothstep(.02,.80,light));cc+=rim*sil*(.25+light)*(1.-a*.5);
  float al=1.-exp(-a*.98);c+=cc*al*tr;tr*=1.-al;if(tr<.02)break;}
 float far=smoothstep(.022,.13,d.y);return vec4(c*far,(1.-tr)*far);}
/* soft sun with corona */
vec3 sun(vec3 d,vec3 sd,float size,vec3 core,vec3 glow){float a=acos(clamp(dot(d,sd),-1.,1.));
 return core*smoothstep(size*1.06,size*.90,a)*1.6+glow*(exp(-a/size*.95)*.60+exp(-a*3.4)*.17+exp(-a*1.2)*.07);}
float shafts(vec3 d,vec3 sd,float t){vec3 m=tang(d,sd);if(m.z<=0.)return 0.;float r=length(m.xy),a=atan(m.y,m.x);
 float s=n3(vec3(cos(a+t*.012)*7.,sin(a+t*.012)*7.,t*.05))*n3(vec3(cos(a-t*.009)*17.,sin(a-t*.009)*17.,3.));return pow(s,1.5)*exp(-r*1.25)*smoothstep(.02,.22,r);}
vec3 base(vec3 d,vec3 sd,vec3 zen,vec3 mid,vec3 hor){float y=max(d.y,0.);vec3 c=mix(hor,mid,1.-exp(-y*6.5));c=mix(c,zen,smoothstep(.16,1.,y));
 float m=max(0.,dot(d,sd));return c+hor*pow(m,5.)*.09*(1.-y);}
float cirrus(vec3 d,float t){float y=max(d.y,0.);vec2 u=d.xz/(y+.20);u=rot(.5)*u;float w=fb3(vec3(u*.6,t*.01));float a=fbm(vec3(u.x*.55+w*1.6+t*.01,u.y*3.4+w*2.,1.));return smoothstep(.48,.86,a)*smoothstep(.03,.25,y);}
/* a ball in the sky with day light on it, returns rgb + alpha */
vec4 planet(vec3 d,vec3 at,float R0,vec3 sd,vec3 a,vec3 b,float seed){vec3 m=tang(d,at);if(m.z<=0.)return vec4(0.);vec2 p=m.xy/R0;float r=length(p);if(r>1.05)return vec4(0.);
 float z=sqrt(max(0.,1.-r*r));vec3 u=normalize(cross(vec3(0,1,0),at)),v=cross(at,u);vec3 n=normalize(u*p.x+v*p.y-at*z);
 float band=fb3(vec3(p.y*5.+fb3(vec3(p*2.4,seed))*1.8,p.x*.8,seed));vec3 c=mix(a,b,smoothstep(.25,.75,band));
 float l=max(0.,dot(n,normalize(sd-at*.55)));float al=smoothstep(1.02,.975,r);return vec4(c*(.42+.95*l)+b*pow(1.-z,2.5)*.45,al*(.80+.20*smoothstep(.0,.35,l)));}
float gear(vec2 p,float R0,float n,float an){p=rot(an)*p;float r=length(p),a=atan(p.y,p.x);float to=R0*(1.+.13*smoothstep(-.25,.25,sin(a*n)));float g=r-to;g=max(g,-(r-R0*.18));for(int i=0;i<5;i++){float b=float(i)*1.2566;g=max(g,-(length(p-vec2(cos(b),sin(b))*R0*.58)-R0*.20));}return g;}
void m(inout vec3 c,vec3 d,float t){if(v(1.)){vec3 q=tang(d,dir(.15,.55));if(q.z<=0.)return;vec2 p=q.xy/.44;float r=length(p),a=atan(p.x,p.y);float in0=smoothstep(1.02,1.,r);vec3 k=mix(mix(LI,vec3(1.),.55),mix(MI,LI,.55),smoothstep(.2,1.,r));c=mix(c,k,in0*.92);c=mix(c,MI*.9,smoothstep(.035,.02,abs(r-1.))+0.);float tk=abs(fract(a/6.2832*12.+.5)-.5)/12.*6.2832*r;c=mix(c,DE,smoothstep(.022,.014,tk)*step(.78,r)*step(r,.92));float tm=abs(fract(a/6.2832*60.+.5)-.5)/60.*6.2832*r;c=mix(c,DE,smoothstep(.010,.005,tm)*step(.86,r)*step(r,.92));
  c=mix(c,mix(MI,DE,.35),smoothstep(.01,-.01,gear(p-vec2(.0,-.34),.20,10.,t*1.2))*.75);c=mix(c,mix(MI,DE,.55),smoothstep(.01,-.01,gear(p-vec2(.29,-.18),.13,7.,-t*1.75))*.75);float h1a=t*.10,h2=t*1.2,h3a=floor(t*2.)*.5236+.5236*pow(fract(t*2.),.12);vec2 a1=vec2(sin(h1a),cos(h1a)),a2=vec2(sin(h2),cos(h2)),a3=vec2(sin(h3a),cos(h3a));c=mix(c,DE,smoothstep(.034,.024,seg(p,vec2(0.),a1*.50)));c=mix(c,DE,smoothstep(.024,.016,seg(p,vec2(0.),a2*.76)));c=mix(c,MI*1.1,smoothstep(.013,.007,seg(p,-a3*.18,a3*.86)));c=mix(c,DE,ball(p,.05));return;}
 if(v(2.)){vec3 q=tang(d,dir(.1,.56));if(q.z<=0.)return;vec2 p=q.xy/.46;float r=length(p);c+=LI*exp(-r*3.)*.35;for(int k=0;k<4;k++){float K=float(k);float R0=1.-.21*K;float an=t*(.5+.25*K)+K*1.3,ti=K*.8+t*.13;vec2 u=rot(ti)*p;float s=cos(an);float e=length(vec2(u.x,u.y/max(.06,abs(s))));float w=.055/max(.35,abs(s)+.2);float g=smoothstep(w,w*.6,abs(e-R0));float fr=step(0.,u.y*s*sin(an));vec3 k0=mix(MI,mix(LI,vec3(1.),.4),.35+.5*fr)*(.8+.35*sin(atan(u.y,u.x)*2.+t));c=mix(c,k0,g*(.70+.30*fr));}c=mix(c,mix(LI,vec3(1.),.5),ball(p,.17));c+=LI*exp(-max(0.,r-.17)*9.)*.6*(1.+.4*sin(t*4.));return;}
 vec3 q=tang(d,dir(.12,.50));if(q.z<=0.)return;vec2 p=q.xy;for(int k=0;k<6;k++){float K=float(k);vec2 o=k==0?vec2(0.):k==1?vec2(.395,.135):k==2?vec2(-.375,.19):k==3?vec2(-.25,-.27):k==4?vec2(.29,-.25):vec2(.66,-.07);float R0=k==0?.25:k==1?.145:k==2?.155:k==3?.105:k==4?.12:.11;float n=k==0?20.:k==1?12.:k==2?13.:k==3?9.:k==4?10.:9.;float an=t*.55*20./n*(k==0?1.:-1.)*(k==5?-1.:1.)+K;float g=gear(p-o,R0,n,an);vec3 k0=mix(mix(DE,MI,.65),mix(MI,LI,.6),fract(K*.37+.2));float sh=.80+.45*smoothstep(-.02,.0,g)*0.+.3*dot(normalize(p-o+1e-4),vec2(-.6,.8))*smoothstep(-.03,.0,g);c=mix(c,DE*.6,smoothstep(.016,.0,gear(p-o-vec2(.012,-.016),R0,n,an))*.35);c=mix(c,k0*sh,smoothstep(.004,-.004,g));c+=LI*exp(-abs(g)*170.)*.28;}}
vec3 sky(vec3 d,float t){LI=mix(C2,vec3(1.),.45);MI=C1*(.92/max(.30,max(C1.r,max(C1.g,C1.b))));MI=mix(C1,MI,.75);DE=C0;DITH=fract(52.9829189*fract(dot(gl_FragCoord.xy,vec2(.06711056,.00583715))));HL=vec4(0.,-1.,0.,2.);float y=max(d.y,0.);float st=mod(SD,3.);float cov=.60+.012*(st-1.);
 vec3 zen=C0*.80+C1*.12,mid=mix(C1,C2,.12),hor=mix(C2,vec3(1.,.97,.92),.34),warm=mix(C2,vec3(1.,.93,.78),.72);vec3 c=base(d,SUN,zen,mid,hor);c=mix(c,mix(vec3(1.),C2,.25),cirrus(d,t*3.+SD)*(.15+.15*st));c+=sun(d,SUN,.050,vec3(1.,.98,.92),warm);c+=warm*shafts(d,SUN,t*4.)*.6;vec4 k=clouds(d,t*1.7,SUN,mix(vec3(1.),C2,.14)*1.05,mix(mix(C0,C1,.72),C2,.34),warm,cov,DITH);c=c*(1.-k.a)+k.rgb;m(c,d,t);c=max(c,0.);float pk=max(c.r,max(c.g,c.b));c*=pk>.8?(.8+.24*(1.-exp(-(pk-.8)/.24)))/pk:1.;c=mix(c,vec3(1.,.995,.97),smoothstep(1.15,2.1,pk)*.9);return c;}
void main() {
    vec3 d = normalize(skyDir);
    d.x = -d.x; // so clocks and notes are the right way round
    vec3 c = max(sky(d, T), 0.0);
    c = mix(c, mix(C1, C2, 0.3) * 0.80, smoothstep(0.01, -0.20, d.y));
    c = c / (1.0 + max(0.0, max(c.r, max(c.g, c.b)) - 1.0) * 0.6);
    c += (h1(vec3(gl_FragCoord.xy, 7.0)) - 0.5) / 255.0;
    fragColor = vec4(c, ColorModulator.z);
}
