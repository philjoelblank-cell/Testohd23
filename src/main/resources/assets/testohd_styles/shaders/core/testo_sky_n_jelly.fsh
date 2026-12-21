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
float jel(vec2 p,float t,float s){p/=s;float pu=.5+.5*sin(t*2.4);p.x/=1.+.18*pu;p.y/=1.-.14*pu;float R0=length(p*vec2(1.,1.15));float dome=smoothstep(.02,-.02,R0-.5)*step(-.05,p.y);float rim=dome*(.32+.9*smoothstep(.22,.52,R0));float te=0.;for(int i=0;i<5;i++){float x=-.34+.17*float(i);float w=x+.09*sin(p.y*7.+t*3.2+float(i)*1.3)*(-p.y);te+=smoothstep(.030,.0,abs(p.x-w))*step(p.y,-.03)*smoothstep(-1.75+.3*abs(x),-.2,p.y);}return rim+te*.55;}
void m(inout vec3 c,vec3 d,float t){float up=max(d.y,0.);vec2 u=d.xz/(up+.28);vec2 q=u*(v(2.)?2.8:4.2)+.35*vec2(sin(t*.8+u.y*3.),cos(t*.7+u.x*3.))+SD;float a=caus(q,t*1.5),b=caus(q*1.63+5.,t*1.8);c+=mix(MI,LI,.5)*(pow(a,3.6)*.85+pow(b,4.)*.5)*.52*smoothstep(.12,.85,up);
 if(v(1.)){for(int i=0;i<4;i++){float K=float(i);float aa=mod(t*.05+K*.55,2.2)-1.1+(K>2.5?3.14:0.);vec3 m0=tang(d,dir(aa,.30+.13*K));if(m0.z<=0.)continue;float s=.20-.03*K;vec2 p=m0.xy/s;p.y-=.12*sin(t*.8+K);float fl=sin(t*1.7+K*2.);float wing=abs(p.x*0.+p.y);float bo=abs(p.y)*(1.1+.25*fl)-.62*exp(-pow((p.x-.05)*1.6,2.))*(1.-.35*step(0.,p.y)*fl);float al=smoothstep(.05,-.05,bo)*step(-1.1,p.x);float ta=ln(p.y-.05*sin(p.x*5.+t*3.),.03)*smoothstep(-1.9,-.6,p.x)*step(p.x,-.4);vec3 k=mix(MI*.5,LI,smoothstep(.1,-.35,bo)*.35+.8*exp(-abs(bo)*22.));c=mix(c,k,max(al*.75,ta*.8));c+=MI*exp(-max(0.,bo)*6.)*.14;}}
 else if(!v(2.)){for(int k=0;k<7;k++){float K=float(k);float aa=(K-3.)*.46+.12*sin(t*.2+K*2.)+(K>4.5?2.4:0.);vec3 m0=tang(d,dir(aa,.30+.25*fract(K*.618+SD*.1)+.08*sin(t*.55+K)));if(m0.z>.2){float s=.12+.13*fract(K*.73+SD*.3);float j=jel(rot(.22*sin(t*.6+K))*m0.xy,t+K*2.,s);vec3 jc=mix(LI,MI*1.3,fract(K*.41));c+=jc*j*.7+jc*exp(-length(m0.xy)/s*2.2)*.18;}}}
 else{for(int k=0;k<5;k++){float K=float(k);vec3 m0=tang(d,dir((K-2.)*.5+.1*sin(t*.3+K),.48+.12*sin(K*4.+t*.25)));if(m0.z<=0.)continue;float r=length(m0.xy),a0=atan(m0.y,m0.x);float R0=.10+.05*r1(K);c+=mix(MI,LI,.6)*(exp(-abs(r-R0*(1.+.03*sin(a0*5.+t*3.)))*95.)*.9+smoothstep(R0,R0*.4,r)*.05+exp(-length(m0.xy-R0*vec2(-.45,.5))*50.)*.9);}}
 for(int k=0;k<3;k++){float K=float(k),N=54.+K*30.;vec4 p=cell(d,N,vec2(.25*sin(t*.3+K),-t*(.75-.12*K)),K+21.);float r=length(p.xy-(p.zw-.5)*.5),R0=.05+.10*p.z;c+=LI*step(.80,p.w)*(smoothstep(.022,.0,abs(r-R0))*.45+smoothstep(.05,0.,r)*.25);}}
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
