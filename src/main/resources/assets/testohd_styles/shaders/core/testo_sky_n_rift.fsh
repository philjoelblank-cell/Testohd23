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
#define AMB .10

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
void m(inout vec3 c,vec3 d,float t){vec3 q=tang(d,dir(0.,.52));if(q.z<=0.)return;vec2 p=q.xy;
 if(v(1.)){vec2 u=p*2.6;float a=9.,b=9.;vec2 id=vec2(0.);vec2 i=floor(u),f=u-i;for(int y=-1;y<=1;y++)for(int x=-1;x<=1;x++){vec2 o=vec2(float(x),float(y));vec3 h=h3(vec3(i+o,SD));float l=length(o+.5+.4*(h.xy-.5)*2.-f);if(l<a){b=a;a=l;id=i+o;}else if(l<b)b=l;}
  float r=length(p);float open=smoothstep(.75,.05,r)*(.8+.2*sin(t*1.3));float cr=smoothstep(.10*open+.015,.0,b-a);vec3 h=h3(vec3(id,SD+4.));float g=fract(t*.18+h.x);vec3 in0=mix(DE,MI,fbm(vec3(p*3.+(h.xy-.5)*.6,t*.4)));c=mix(c,in0*(.6+1.4*pow(max(0.,sin(g*PI)),4.)),open*.75);c+=mix(MI,LI,.6)*cr*(.35+1.2*exp(-r*2.2))*(1.+.4*sin(t*4.+h.y*20.));c+=LI*exp(-r*7.)*.6;return;}
 if(v(2.)){p*=1.05;float op=.27*(.9+.1*sin(t*.8))*smoothstep(0.,.07,abs(fract(t/6.)-.5)+.03);float lid=op*(1.-pow(abs(p.x)/.62,2.));float e=lid-abs(p.y);float in0=smoothstep(0.,.012,e);vec2 g=p-vec2(.10*sin(t*.6),.03*sin(t*.9));float r=length(g),a=atan(g.y,g.x);vec3 k=mix(LI*.95,MI,smoothstep(.0,.6,abs(p.x)));float ir=smoothstep(.215,.205,r);float fb=.45+.8*n3(vec3(cos(a)*11.,sin(a)*11.,r*9.-t));vec3 ic=mix(LI,MI*1.1,smoothstep(.07,.2,r))*fb;ic=mix(ic,vec3(.01),smoothstep(.012,.004,abs(g.x)-.045*sqrt(max(0.,1.-pow(g.y/.19,2.)))));k=mix(k*.35,ic*1.3,ir);k+=vec3(1.)*exp(-length(g-vec2(-.07,.08))*45.);c=mix(c,k,in0);c+=mix(MI,LI,.4)*exp(-abs(e)*34.)*1.1*step(abs(p.x),.66)+MI*exp(-max(0.,-e)*7.)*.35*exp(-abs(p.x)*1.4);return;}
 float w=.0;float x=p.x;float yy=p.y*2.4;w=(n3(vec3(yy*1.3,SD,1.))-.5)*.34+(n3(vec3(yy*4.,SD,t*.5))-.5)*.10;float wd=.105*sqrt(max(0.,1.-pow(p.y/.62,2.)))*(.8+.25*sin(t*1.2+yy*2.));float e=wd-abs(x-w);float in0=smoothstep(0.,.008,e);vec3 k=mix(DE*.4,MI*1.3,fbm(vec3(p*4.+vec2(0.,t*.35),t*.2)))+LI*stars(normalize(vec3(p*1.3+vec2(t*.05,0.),1.)),50.,t);c=mix(c,k,in0);c+=LI*exp(-abs(e)*70.)*1.5*step(abs(p.y),.64)+MI*exp(-max(0.,-e)*9.)*.65*smoothstep(.95,.3,abs(p.y));
 for(int k0=0;k0<4;k0++){float K=float(k0),id=floor(t*3.+K*.4),f=fract(t*3.+K*.4);vec3 r=h3(vec3(id,K,SD));float y0=(r.x-.5)*.9;float sx=r.y>.5?1.:-1.;vec2 u=p-vec2(w,y0);float yb=(n3(vec3(u.x*9.*sx,id,K))-.5)*.30*abs(u.x)*3.;c+=LI*ln(u.y-yb,.007)*step(0.,u.x*sx)*smoothstep(.42,.05,abs(u.x))*(1.-f);}}
vec3 sky(vec3 d,float t){LI=mix(C2,vec3(1.),.30);MI=C1*(.95/max(.30,max(C1.r,max(C1.g,C1.b))));MI=mix(C1,MI,.75);DE=C0;DITH=fract(52.9829189*fract(dot(gl_FragCoord.xy,vec2(.06711056,.00583715))));float y=max(d.y,0.);float st=mod(SD,3.);
 vec3 c=mix(mix(C0,C1,.42)*.42,C0*.16+vec3(.004,.004,.010),smoothstep(0.,.62,y));float n=fbm(d*(1.7+.5*st)+SD+vec3(0.,t*.012,0.)),q=fbm(d*3.1+n*1.7+SD*2.);
 c+=MI*pow(n,2.7)*(.55+.35*st)*.75+mix(C1,C2,.4)*pow(q,3.4)*.75;c+=mix(LI,vec3(1.),.4)*(stars(d,58.+9.*st,t*1.6)+.7*stars(d.yzx,112.,t*1.6))*smoothstep(.02,.25,y);
 m(c,d,t);return max(c,0.);}
void main() {
    vec3 d = normalize(skyDir);
    d.x = -d.x; // so clocks and notes are the right way round
    vec3 c = max(sky(d, T), 0.0);
    c = mix(c, mix(C1, C2, 0.3) * 0.25, smoothstep(0.01, -0.12, d.y));
    c = c / (1.0 + max(0.0, max(c.r, max(c.g, c.b)) - 1.0) * 0.6);
    c += (h1(vec3(gl_FragCoord.xy, 7.0)) - 0.5) / 255.0;
    fragColor = vec4(c, ColorModulator.z);
}
