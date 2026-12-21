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
void m(inout vec3 c,vec3 d,float t){if(v(0.)){vec3 q=tang(d,dir(0.,.48));if(q.z<=0.)return;vec2 p=q.xy;p.y+=.52;p.x+=.012*sin(t*.8+p.y*3.)*p.y;float g=9.,gl=0.;vec2 u=p;float sc=1.;float le=0.;for(int i=0;i<8;i++){float I=float(i);float L=.30;float l=seg(u,vec2(0.),vec2(0.,L))/sc;float w=.026*pow(.72,I);g=min(g,l-w);float pu=exp(-pow(fract(t*.35)*9.-I-u.y/L,2.)*1.6);gl+=pu*exp(-max(0.,l-w)*70.);u.y-=L;u.x=abs(u.x);float an=.50+.045*sin(t*.9+I)+.06*I*.3;u=rot(-an)*u;u*=1.36;sc*=1.36;if(i>3){float f=length(u-vec2(0.,.1))/sc;le+=exp(-f*(46.+I*6.))*(.6+.4*sin(t*3.+I*4.+u.x*3.));}}
  c=mix(c,mix(MI*.55,LI,smoothstep(.0,.9,p.y)*.55),smoothstep(.004,-.004,g));c+=mix(MI,LI,.4)*exp(-max(0.,g)*26.)*.38+LI*gl*1.2+mix(MI,LI,.7)*le*.85;c+=MI*exp(-length(p-vec2(0.,.75))*2.6)*.28;for(int k=0;k<3;k++){float K=float(k);vec4 z=cell(d,44.+K*22.,vec2(.3*sin(t*.4+K),t*(.30-.05*K)),K+7.);c+=mix(MI,LI,.7)*step(.74,z.w)*exp(-length(z.xy-(z.zw-.5)*.5)*24.)*(.6+.4*sin(t*3.+z.z*30.));}return;}
 if(v(1.)){float az=atan(d.x,d.z),y=d.y;for(int k=2;k>=0;k--){float K=float(k),N=13.+K*8.;float x=az/(2.*PI)*N+K*.37;float i=floor(x);float r=h1(vec3(mod(i+N,N),K,SD));vec2 p=vec2((fract(x)-.5)/N*2.*PI,y);float s=(.24+.26*r)*(1.-.18*K);p/=s;p.x+=.05*sin(t*.8+r*9.)*p.y;float st=max(abs(p.x)-.075+.03*p.y,max(-p.y,p.y-.95));float ca=max(length((p-vec2(0.,.90))*vec2(.95,1.25))-.52,.86-.10*cos(p.x*9.)-p.y);vec3 k0=mix(MI,LI,.25+.5*r);float pu=.65+.35*sin(t*1.8+r*20.);c=mix(c,mix(DE,k0,.55)*(1.-.2*K),smoothstep(.02,-.02,st)*step(0.,y));c=mix(c,k0*(.35+.85*smoothstep(.8,1.35,p.y))*(1.-.2*K),smoothstep(.02,-.02,ca)*step(0.,y));vec2 u=vec2(p.x*4.6,(p.y-.9)*5.6);vec2 f=fract(u)-.5;c+=mix(LI,vec3(1.),.3)*ball(f,.24)*step(ca,-.03)*pu*step(.4,h1(vec3(floor(u),r*9.)));c+=k0*exp(-max(0.,ca)*7.)*.34*pu;c+=LI*exp(-max(0.,abs(p.y-.84))*26.)*step(abs(p.x),.45)*.5*pu;}for(int k=0;k<4;k++){float K=float(k);vec4 z=cell(d,30.+K*18.,vec2(.25*sin(t*.5+K*2.),-t*(.42-.06*K)),K+17.);c+=mix(MI,LI,.6)*step(.60,z.w)*(exp(-length(z.xy-(z.zw-.5)*.5)*22.)*1.3)*(.55+.45*sin(t*2.6+z.z*30.));}return;}
 float az=atan(d.x,d.z);for(int k=0;k<7;k++){float K=float(k);float a0=(K-3.)*.36+.1*r1(K);vec3 q=tang(d,dir(a0,1.10));if(q.z<=0.)continue;float r=length(q.xy);float s=0.;for(int j=0;j<9;j++){float J=float(j);float x0=(J-4.)*.075;vec2 u=vec2(q.x-x0-.05*sin(q.y*4.+t*1.1+J*.8+K),q.y);float L=-.55-.55*r1(J+K*9.);float on=step(u.y,.25)*smoothstep(L,L+.12,u.y);float bead=pow(.5+.5*cos(u.y*62.+J*2.),4.);c+=mix(MI,LI,.35+.5*r1(J*3.+K))*(ln(u.x,.0045)*.45+exp(-abs(u.x)*150.)*bead*1.3)*on*(.45+.75*pow(.5+.5*sin(u.y*5.+t*2.6+J+K*2.),3.))*.75;}}}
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
