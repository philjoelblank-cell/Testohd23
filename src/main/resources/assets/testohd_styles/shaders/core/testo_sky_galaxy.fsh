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

vec3 sky(vec3 d,float t){
 float n=fbm(d*2.2+vec3(0,t*.006,0));float m=fbm(d*3.3+n*1.6+7.);
 vec3 c=vec3(.014,.012,.045)+vec3(.20,.07,.36)*pow(n,2.4)*1.5+vec3(.04,.16,.34)*pow(m,3.)*2.;
 c+=vec3(.9,.92,1.)*(stars(d,60.,t)+.7*stars(d.yzx,110.,t));
 vec3 q=tang(d,normalize(vec3(.12,.50,1.)));
 if(q.z>0.){vec2 p=rot(.45)*q.xy;p.y*=1.7;p*=.88;float r=length(p),a=atan(p.y,p.x);
  float sp=a*2.+log(r+.03)*5.2-t*.16;                       /* two arms, slowly turning */
  vec2 e=vec2(cos(a-t*.08),sin(a-t*.08))*r;
  float dust=fb3(vec3(e*6.,3.));float arm=pow(.5+.5*cos(sp+dust*2.2),2.2);
  float disc=exp(-r*2.7);
  vec3 ac=mix(vec3(1.,.78,.55),vec3(.45,.42,1.),smoothstep(.05,.45,r));ac=mix(ac,vec3(.95,.35,.80),smoothstep(.55,.9,dust)*.7);
  c+=ac*arm*disc*(.35+1.5*dust)*1.35;
  c+=vec3(1.,.86,.66)*(exp(-r*r*90.)*1.4+exp(-r*9.)*.55);
  c+=vec3(1.)*step(.80,h1(floor(vec3(e*95.,2.))))*arm*disc*.42;}
 for(int k=0;k<2;k++){float per=4.6+float(k)*2.3,id=floor(t/per+float(k)*.4),f=fract(t/per+float(k)*.4)*per;
  vec3 r=h3(vec3(id,float(k),5.));vec3 s=tang(d,normalize(vec3(r.x*1.6-.8,.45+.5*r.y,1.)));
  if(s.z>0.&&f<1.1){vec2 p=rot(.35+r.z*.6)*s.xy;float x=p.x+f*1.5-.75;
   c+=vec3(.85,.92,1.)*smoothstep(.0045,.0,abs(p.y))*smoothstep(.42,0.,x)*step(0.,x)*smoothstep(1.1,.5,f)*1.3;}}
 return c;}
vec3 tone(vec3 c){float l=max(c.r,max(c.g,c.b))*.55+dot(c,vec3(.3,.59,.11))*.45;l=l/(1.+.25*l);vec3 r=l<.30?mix(C0*.10,mix(C0,C1,.35)*.62,l/.30):l<.62?mix(mix(C0,C1,.35)*.62,C1*1.05,(l-.30)/.32):mix(C1*1.05,mix(C2,vec3(1.),.45),min(1.,(l-.62)/.45));return mix(c,r,KK>1.5?0.:KK);}

void main() {
    vec3 d = normalize(skyDir);
    vec3 c = tone(max(sky(d, T), 0.0));
    vec3 hz = mix(vec3(.16,.12,.36), mix(C1, C2, 0.3) * (KK > 1.5 ? 1.0 : 0.55), min(KK, 1.0));
    c = mix(c, hz * (KK > 1.5 ? 0.80 : 0.45), smoothstep(0.01, KK > 1.5 ? -0.20 : -0.06, d.y));
    c = c / (1.0 + max(0.0, max(c.r, max(c.g, c.b)) - 1.0) * 0.6);
    c += (h1(vec3(gl_FragCoord.xy, 7.0)) - 0.5) / 255.0;
    fragColor = vec4(c, ColorModulator.z);
}
