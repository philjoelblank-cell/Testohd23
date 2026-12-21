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

vec3 sky(vec3 d,float t){vec3 cc=normalize(vec3(.0,.42,1.));vec3 q=tang(d,cc);
 vec2 p=q.xy*3.3;float r=length(p);
 vec3 sd=d;if(q.z>0.)sd=normalize(d+(cc-d)*.35/(r*r+.55));  /* light bends around the hole */
 float n=fbm(sd*2.4+3.);
 vec3 c=vec3(.012,.006,.028)+vec3(.22,.06,.40)*pow(n,2.8)*1.5+vec3(.85,.82,1.)*(stars(sd,64.,t)+.6*stars(sd.zxy,110.,t));
 if(q.z>0.){p=rot(-.20)*p;r=length(p);float a=atan(p.y,p.x);
  float hole=smoothstep(.50,.47,r);c*=1.-hole;
  /* lensed ring over and under the hole */
  float rr=(r-.62)/.17;float ang=a*3.-t*.9;float g=fb3(vec3(cos(a-t*.55)*2.6,sin(a-t*.55)*2.6,r*13.));
  c+=mix(vec3(.62,.22,1.),vec3(1.,.80,.92),g)*exp(-rr*rr)*(.35+1.1*g)*.9;
  c+=vec3(1.,.92,1.)*exp(-pow((r-.505)/.014,2.))*.95;
  /* the disc in front */
  vec2 e=vec2(p.x,p.y*6.2);float er=length(e),ea=atan(e.y,e.x);
  float sw=ea-t*1.6/(er+.35);float b=fb3(vec3(cos(sw)*3.,sin(sw)*3.,er*5.5));
  float disc=smoothstep(.62,.80,er)*exp(-max(0.,er-.8)*1.35);
  float front=step(p.y,0.)+(1.-step(p.y,0.))*(1.-smoothstep(.56,.48,r));
  float dop=1.+.65*smoothstep(1.2,-1.2,p.x);
  vec3 dc=mix(vec3(.45,.12,.95),vec3(1.,.62,.90),b);dc=mix(dc,vec3(1.,.96,.98),exp(-max(0.,er-.75)*3.2));
  c+=dc*disc*front*(.25+1.35*b)*dop*.95;
  c+=vec3(.40,.12,.70)*exp(-r*1.5)*.30*(1.-hole);}
 return c;}
vec3 tone(vec3 c){float l=max(c.r,max(c.g,c.b))*.55+dot(c,vec3(.3,.59,.11))*.45;l=l/(1.+.25*l);vec3 r=l<.30?mix(C0*.10,mix(C0,C1,.35)*.62,l/.30):l<.62?mix(mix(C0,C1,.35)*.62,C1*1.05,(l-.30)/.32):mix(C1*1.05,mix(C2,vec3(1.),.45),min(1.,(l-.62)/.45));return mix(c,r,KK>1.5?0.:KK);}

void main() {
    vec3 d = normalize(skyDir);
    vec3 c = tone(max(sky(d, T), 0.0));
    vec3 hz = mix(vec3(.17,.08,.30), mix(C1, C2, 0.3) * (KK > 1.5 ? 1.0 : 0.55), min(KK, 1.0));
    c = mix(c, hz * (KK > 1.5 ? 0.80 : 0.45), smoothstep(0.01, KK > 1.5 ? -0.20 : -0.06, d.y));
    c = c / (1.0 + max(0.0, max(c.r, max(c.g, c.b)) - 1.0) * 0.6);
    c += (h1(vec3(gl_FragCoord.xy, 7.0)) - 0.5) / 255.0;
    fragColor = vec4(c, ColorModulator.z);
}
