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
void m(inout vec3 c,vec3 d,float t){if(v(1.)){for(int k=0;k<14;k++){float K=float(k);float az=(K-6.5)*.24;float sw=sin(t*(.7+.23*mod(K,3.))+K*1.3);vec3 o=vec3(sin(az)*1.4,-.05,cos(az)*1.4);vec3 b=normalize(vec3(sw*.9,1.0+.3*sin(t*.5+K),.15*cos(t+K)));vec3 nn=normalize(cross(o,b));float ds=abs(dot(d,nn));float up=dot(d,normalize(cross(nn,o)));float on=smoothstep(0.,.05,up)*step(0.,dot(d,o)+.35);vec3 k0=mod(K,3.)<.5?LI:mod(K,3.)<1.5?MI*1.3:mix(MI,LI,.5);float fl=.55+.45*step(.0,sin(t*3.+K*2.));c+=k0*(ln(ds,.006)*1.3+exp(-ds*38.)*.42)*on*fl*exp(-up*.5);}return;}
 if(v(2.)){vec2 u=vec2(atan(d.x,d.z)*3.6,d.y*5.4);vec2 s=vec2(1.,1.7320508);vec4 hc=floor(vec4(u,u-vec2(.5,1.))/s.xyxy)+.5;vec4 h=vec4(u-hc.xy*s,u-(hc.zw+.5)*s);vec4 e=dot(h.xy,h.xy)<dot(h.zw,h.zw)?vec4(h.xy,hc.xy):vec4(h.zw,hc.zw+9.);vec2 a=abs(e.xy);float ed=.5-max(dot(a,s*.5),a.x);float r=h1(vec3(e.zw,SD));float rg=length(e.zw*vec2(.5,.9)-vec2(0.,2.));float w=pow(.5+.5*sin(rg*1.6-t*3.2),6.);float bl=pow(.5+.5*sin(t*1.7+r*40.),12.);c+=mix(MI,LI,.35)*smoothstep(.055,.0,ed)*(.30+1.3*w)*smoothstep(0.,.12,d.y);c+=MI*(w*.28+bl*.65)*smoothstep(.0,.3,ed)*smoothstep(0.,.12,d.y);return;}
 vec3 q=tang(d,dir(0.,.36));if(q.z>0.){vec2 p=q.xy;float r=length(p);float R0=.34;float sl=step(.0,sin((p.y-.05)*52.+t*2.2)+.35+p.y*7.);float on=smoothstep(R0,R0*.985,r)*(p.y>.06?1.:sl);vec3 k=mix(MI*1.25,LI*1.1,smoothstep(-.3,.3,p.y));c=mix(c,k,on);c+=MI*exp(-max(0.,r-R0)*5.)*.55;for(int k0=0;k0<3;k0++){float f=fract(t*.35+float(k0)/3.);c+=LI*ln(r-R0-f*.5,.006)*(1.-f)*.9;}}
 float y=d.y;if(y>.0){float z=.14/(y+.02);vec2 g=vec2(d.x/(max(.05,length(d.xz)))*z*6.,z*3.+t*1.6);if(d.y>.42){float zz=(d.y-.42)*3.;vec2 u=vec2(d.x,d.z)/(d.y)*5.;u.y+=t*1.8;vec2 f=abs(fract(u)-.5);c+=MI*(smoothstep(.46,.5,f.x)+smoothstep(.46,.5,f.y))*.55*min(1.,zz);}}}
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
