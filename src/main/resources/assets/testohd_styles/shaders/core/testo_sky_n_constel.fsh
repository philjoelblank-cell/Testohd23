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
void m(inout vec3 c,vec3 d,float t){if(v(2.)){vec3 po=dir(.1,.75);vec3 q=tang(d,po);float r=acos(clamp(dot(d,po),-1.,1.)),a=atan(q.y,q.x);if(q.z<0.)a+=PI;for(int k=0;k<2;k++){float N=46.+float(k)*37.;float i=floor(r*N),f=fract(r*N)-.5;vec3 h=h3(vec3(i,float(k),SD));float an=mod(a-t*(.12+.10*h.x)+h.y*6.28,2.09);float L=.5+1.1*h.z;c+=mix(MI,LI,h.x)*smoothstep(.34,.0,abs(f))*smoothstep(0.,.03,an)*smoothstep(L,.0,an)*(.35+.9*exp(-an*5.))*step(.25,h.z);}return;}
 if(v(1.)){vec3 q=tang(d,dir(0.,.60));if(q.z<=0.)return;vec2 p=rot(t*.08)*q.xy;float r=length(p),a=atan(p.y,p.x);float g=0.;g+=ln(r-.52,.0045)+ln(r-.40,.003)+ln(r-.56,.0025)+ln(r-.16,.003);float s=PI/6.;float aa=mod(a,s)-s*.5;g+=ln(aa*r,.0022)*step(.40,r)*step(r,.52);
  vec2 u=rot(-t*.30)*q.xy;float ua=atan(u.y,u.x),ur=length(u);for(int k=0;k<3;k++){float K=float(k);float st=cos(PI/7.)/cos(mod(ua*3.+K*2.09,2.*PI/7.)-PI/7.);g+=ln(ur-(.36-.09*K)*st,.0035)*.8;}float tick=ln(mod(atan(p.y,p.x)*60./6.283,1.)-.5,.25)*step(.565,r)*step(r,.59);g+=tick*.6;
  float sc=pow(.5+.5*cos(a-t*1.4),12.);c+=mix(MI,LI,.45)*g*(.55+1.3*sc)+MI*exp(-r*3.2)*.22;for(int k=0;k<12;k++){float an=float(k)*s+s*.5;vec2 o=p-vec2(cos(an),sin(an))*.46;c+=LI*exp(-length(o)*70.)*(1.+sin(t*3.+float(k)*2.));}return;}
 float az=atan(d.x,d.z),N=9.;vec2 u=vec2(az/(2.*PI)*N*1.9,d.y*5.2);N=N*1.9;vec2 i=floor(u);vec3 g=vec3(0.);vec2 pt[9];for(int k=0;k<9;k++){vec2 o=i+vec2(mod(float(k),3.)-1.,floor(float(k)/3.)-1.);vec3 h=h3(vec3(mod(o.x+17.,17.),o.y,SD));pt[k]=o+.5+.36*vec2(sin(t*.5*h.x+h.y*6.),cos(t*.45*h.y+h.z*6.));}
 for(int k=0;k<9;k++){float l=length(u-pt[k]);g+=LI*(exp(-l*l*420.)*1.8+exp(-l*13.)*.35)*(.7+.5*sin(t*2.5+float(k)));if(k!=4){float s0=seg(u,pt[4],pt[k]);float L=length(pt[4]-pt[k]);float on=smoothstep(1.35,.9,L);float al=clamp(dot(u-pt[4],pt[k]-pt[4])/(L*L),0.,1.);float pk=exp(-pow((al-fract(t*.45+float(k)*.17))*9.,2.));g+=mix(MI,LI,.3)*ln(s0,.022)*on*(.40+1.6*pk);}}c+=g*smoothstep(.02,.16,d.y)*.95;}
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
