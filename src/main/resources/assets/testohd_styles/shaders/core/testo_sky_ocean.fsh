#version 330

#moj_import <minecraft:dynamictransforms.glsl>

// Testo live sky. ColorModulator = (seconds, tint, alpha, -), TextureMat = colours of the pack (deep, main, light)
#define T ColorModulator.x
#define KK ColorModulator.y
#define C0 TextureMat[0].rgb
#define C1 TextureMat[1].rgb
#define C2 TextureMat[2].rgb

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
float jelly(vec2 p,float t,float s){p/=s;float pu=.5+.5*sin(t*1.7);p.x/=1.+.16*pu;p.y/=1.-.12*pu;
 float dome=smoothstep(.02,-.02,length(p*vec2(1.,1.15))-.5)*step(-.05,p.y);
 float rim=dome*(.32+.9*smoothstep(.22,.52,length(p*vec2(1.,1.15))));
 float te=0.;for(int i=0;i<5;i++){float x=-.34+.17*float(i);float w=x+.07*sin(p.y*7.+t*2.2+float(i)*1.3)*(-p.y);
  te+=smoothstep(.030,.0,abs(p.x-w))*step(p.y,-.03)*smoothstep(-1.75+.3*abs(x),-.2,p.y);}
 return rim+te*.55;}
vec3 sky(vec3 d,float t){float y=d.y;float up=max(y,0.);
 vec3 c=mix(vec3(.010,.085,.150),vec3(.03,.33,.46),pow(up,.9));
 vec2 u=d.xz/(up+.28);
 vec2 q=u*4.2+.35*vec2(sin(t*.5+u.y*3.),cos(t*.43+u.x*3.));
 float a=caus(q,t),b=caus(q*1.63+5.,t*1.2);float ca=pow(a,3.6)*.85+pow(b,4.)*.5;
 c+=vec3(.35,.95,.92)*ca*.55*smoothstep(.12,.85,up);
 float az=atan(d.z,d.x);float sh=n3(vec3(cos(az)*5.,sin(az)*5.,t*.16))*n3(vec3(cos(az)*13.,sin(az)*13.,t*.24+4.));
 c+=vec3(.20,.72,.76)*pow(sh,1.5)*1.25*smoothstep(-.02,.75,up);
 for(int k=0;k<6;k++){float K=float(k);float aa=(K-2.5)*.52+.10*sin(t*.11+K*2.)+step(3.5,K)*step(K,4.5)*2.6;vec3 cd=normalize(vec3(sin(aa),.30+.22*fract(K*.618)+.05*sin(t*.35+K)+.12*mod(K,2.),cos(aa)));
  vec3 m=tang(d,cd);if(m.z>.2){float s=.13+.13*fract(K*.73+.2);float j=jelly(rot(.18*sin(t*.4+K))*m.xy,t+K*2.,s);
   vec3 jc=mix(vec3(.45,.95,1.),vec3(.95,.55,.92),fract(K*.41));c+=jc*j*.62+jc*exp(-length(m.xy)/s*2.2)*.16;}}
 for(int k=0;k<3;k++){float K=float(k),N=64.+K*30.;vec4 p=cell(d,N,vec2(.25*sin(t*.2+K),-t*(.32-.06*K)),K+21.);
  float r=length(p.xy-(p.zw-.5)*.5);float on=step(.86,p.w);float R0=.05+.09*p.z;
  c+=vec3(.6,1.,1.)*on*(smoothstep(.022,.0,abs(r-R0))*.38+smoothstep(.05,0.,r)*.28);}
 return c;}
vec3 tone(vec3 c){float l=max(c.r,max(c.g,c.b))*.55+dot(c,vec3(.3,.59,.11))*.45;l=l/(1.+.25*l);vec3 r=l<.30?mix(C0*.10,mix(C0,C1,.35)*.62,l/.30):l<.62?mix(mix(C0,C1,.35)*.62,C1*1.05,(l-.30)/.32):mix(C1*1.05,mix(C2,vec3(1.),.45),min(1.,(l-.62)/.45));return mix(c,r,KK>1.5?0.:KK);}

void main() {
    vec3 d = normalize(skyDir);
    vec3 c = tone(max(sky(d, T), 0.0));
    vec3 hz = mix(vec3(.05,.34,.42), mix(C1, C2, 0.3) * (KK > 1.5 ? 1.0 : 0.55), min(KK, 1.0));
    c = mix(c, hz * (KK > 1.5 ? 0.80 : 0.45), smoothstep(0.01, KK > 1.5 ? -0.20 : -0.06, d.y));
    c = c / (1.0 + max(0.0, max(c.r, max(c.g, c.b)) - 1.0) * 0.6);
    c += (h1(vec3(gl_FragCoord.xy, 7.0)) - 0.5) / 255.0;
    fragColor = vec4(c, ColorModulator.z);
}
