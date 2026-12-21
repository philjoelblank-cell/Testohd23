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
float bo(vec2 p,float s){float x=0.,a=.17,y=p.y*3.;for(int i=0;i<4;i++){x+=a*(n3(vec3(y,s,float(i)*7.))-.5)*2.;y*=2.1;a*=.52;}return abs(p.x-x);}
void m(inout vec3 c,vec3 d,float t){float y=max(d.y,0.);vec2 u=d.xz/(y+.24);float w=fb3(vec3(u*1.1+t*.06+SD,t*.05)),n=fbm(vec3(u*1.35+w*1.7+vec2(t*.07,t*.03),t*.05+SD));vec3 cl=mix(DE*.45,mix(MI,LI,.15)*.75,smoothstep(.3,.8,n));if(v(1.)){float r0=length(u);cl*=.45+.9*pow(.5+.5*sin(atan(d.z,d.x)*3.+log(r0+.2)*5.-t*1.3+n*4.),1.5);}c=mix(c,cl,(v(2.)?.45:.88)*smoothstep(.36,.60,n+.10)*smoothstep(0.,.10,y));
 for(int k=0;k<5;k++){float K=float(k),per=1.0+K*.55,id=floor(t/per+K*.37),f=fract(t/per+K*.37)*per;vec3 r=h3(vec3(id,K,9.+SD));float fl=exp(-f*5.)+.75*exp(-pow((f-.18)*13.,2.))+.5*exp(-pow((f-.38)*13.,2.));if(fl<.01)continue;float aa=(r.x-.5)*2.2+(k>=3?3.14:0.);vec3 q=tang(d,dir(aa,v(2.)?.50:.38));if(q.z<=0.)continue;vec2 p=q.xy;
  if(v(2.)){float g=0.;for(int j=0;j<5;j++){float J=float(j);vec2 o=rot((J-2.)*.24)*(p+vec2(0.,.30));float b=bo(o,id*3.+J);g+=(smoothstep(.007,.0,b)*1.2+exp(-b*34.)*.30)*smoothstep(0.,.05,o.y)*smoothstep(.85,.35,o.y);}c+=mix(MI*1.2,LI,smoothstep(.1,-.3,p.y))*g*fl;c+=MI*fl*exp(-length((p-vec2(0.,.22))*vec2(1.,2.6))*4.)*.8;continue;}
  float top=smoothstep(.46,.30,p.y)*smoothstep(-.46,-.38,p.y);float b=bo(p,id*3.1+K);float th=v(1.)?.4:1.;c+=mix(LI,vec3(1.),.5)*(smoothstep(.008,.0,b)*1.7+exp(-b*26.)*.5)*top*fl*th;vec2 v2=rot(.55*(r.y>.5?1.:-1.))*(p-vec2(0.,.02));float b2=bo(v2,id*5.7+K+2.);c+=LI*(smoothstep(.005,.0,b2)+exp(-b2*40.)*.25)*smoothstep(.10,.0,v2.y)*smoothstep(-.30,-.22,v2.y)*fl*th;c+=mix(MI,LI,.5)*fl*exp(-length(p-vec2(0.,.30))*3.)*(.25+1.4*n);}
 if(v(1.))for(int k=0;k<2;k++){float K=float(k);vec4 q=cell(d,150.+K*70.,vec2(t*2.,t*(26.-K*6.)),K+41.);c+=LI*step(.78,q.w)*smoothstep(.05,.0,abs(q.x-(q.z-.5)*.7))*.13*smoothstep(.9,.3,d.y);}}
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
