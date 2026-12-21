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
void m(inout vec3 c,vec3 d,float t){float y=max(d.y,0.);if(v(1.)){for(int i=0;i<60;i++){float I=float(i);float a=t*(.55+.25*r1(I))+I*2.4,b=r1(I+70.)*6.28+t*.2;float R0=.22+.10*sin(t*.6+I);vec3 q=tang(d,dir(.45*sin(t*.23)+cos(a)*R0*1.7,.50+.10*sin(t*.31)+sin(a)*R0*.8+.05*sin(b)));if(q.z<=0.)continue;vec2 p=rot(-(cos(a)*.5))*q.xy;p.x*=sin(a)>0.?1.:-1.;float s=.028;p/=s;if(abs(p.x)>1.6||abs(p.y)>1.)continue;float bo=length(p*vec2(.95,2.4))-.9;float ta=max(abs(p.y)-.45*(-p.x-.7),max(-p.x-1.5,p.x+.75));float g=min(bo,ta);float sh=pow(.5+.5*sin(a*2.+t*2.),4.);c=mix(c,mix(mix(MI,DE,.25),mix(LI,vec3(1.),.5),.25+.75*sh*step(-.2,p.y)),smoothstep(.12,-.05,g));}}
 else{int n=v(2.)?5:8;for(int k=0;k<8;k++){if(k>=n)break;float K=float(k);float sp=(v(2.)?.032:.055)*(1.+.5*r1(K));float az=mod(t*sp+r1(K+2.)*2.8,2.8)-1.4;float el=.26+.52*fract(K*.618+.1)+.035*sin(t*.8+K*2.);vec3 q=tang(d,dir(az+(K>5.5?2.8:0.),el));if(q.z<=0.)continue;float s=(v(2.)?.115:.095)*(.75+.5*r1(K+7.));vec2 p=q.xy/s;if(abs(p.x)>2.8||abs(p.y)>1.6)continue;
  if(v(2.)){float fl=sin(t*1.8+K*2.);float sh=length(p*vec2(1.,1.45))-.80;float he=length((p-vec2(1.05,.10+.03*fl))*vec2(1.,1.25))-.24;float f1=length(rot(.9+.55*fl)*(p-vec2(.55,-.42))*vec2(1.,3.2)-vec2(.25,0.))-.55;float f2=length(rot(-.5-.35*fl)*(p-vec2(-.62,-.35))*vec2(1.6,3.2))-.40;vec3 sk=mix(MI,LI,.45);c=mix(c,sk*.8,smoothstep(.05,-.04,min(f1,f2)));c=mix(c,sk,smoothstep(.05,-.04,he));vec2 u=p*2.6;vec2 hx=vec2(u.x+.5*mod(floor(u.y*1.15),2.),u.y*1.15);vec2 f=abs(fract(hx)-.5);float li=smoothstep(.36,.46,max(f.x,f.y));vec3 kk=mix(mix(DE,MI,.7),MI*1.1,smoothstep(-.6,.5,p.y))*(1.-.45*li);c=mix(c,kk,smoothstep(.05,-.04,sh));c+=LI*exp(-abs(sh)*16.)*.25;c=mix(c,DE*.4,ball(p-vec2(1.13,.14),.045));continue;}
  float wv=.16*sin(p.x*2.6-t*5.+K*2.)*smoothstep(.9,-1.6,p.x);p.y-=wv;float bo=abs(p.y)-.40*sqrt(max(0.,1.-pow((p.x-.12)/1.05,2.)))*(1.-.30*smoothstep(.2,-1.,p.x));bo=max(bo,abs(p.x-.12)-1.05);float tl=clamp((-p.x-.75)/1.15,0.,1.);float ta=max(abs(p.y-.05*sin(t*4.+p.x*5.+K))-(.07+.62*tl)*(1.-.35*smoothstep(.12,.0,abs(p.y)/(.1+tl))),max(-p.x-1.95,p.x+.72));float fi=max(abs(p.y-.42-.12*sin(p.x*3.+t*2.))-.20,abs(p.x+.05)-.42);float pe=length((rot(.7+.4*sin(t*3.+K))*(p-vec2(.38,-.34)))*vec2(1.5,3.4))-.42;float sp0=smoothstep(.50,.56,n3(vec3(p*1.6,K*7.+SD)));vec3 A=mix(mix(LI,vec3(1.),.75),MI*1.1,sp0);vec3 F=mix(LI,vec3(1.),.3);c=mix(c,F*(.75+.35*sin(p.y*22.)),smoothstep(.05,-.04,min(ta,min(fi,pe)))*.72);c=mix(c,A*(.82+.30*smoothstep(-.4,.4,p.y)),smoothstep(.05,-.04,bo));c=mix(c,vec3(.02),ball(p-vec2(.88,.09),.055));}}
 for(int k=0;k<2;k++){float K=float(k),N=46.+K*30.;vec4 p=cell(d,N,vec2(.2*sin(t*.5+K),-t*.7),K+21.);float r=length(p.xy-(p.zw-.5)*.5),R0=.06+.10*p.z;c+=vec3(1.)*step(.84,p.w)*smoothstep(.022,.0,abs(r-R0))*.55;}}
vec3 sky(vec3 d,float t){LI=mix(C2,vec3(1.),.45);MI=C1*(.92/max(.30,max(C1.r,max(C1.g,C1.b))));MI=mix(C1,MI,.75);DE=C0;DITH=fract(52.9829189*fract(dot(gl_FragCoord.xy,vec2(.06711056,.00583715))));HL=vec4(0.,-1.,0.,2.);float y=max(d.y,0.);float st=mod(SD,3.);float cov=.58+.012*(st-1.);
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
