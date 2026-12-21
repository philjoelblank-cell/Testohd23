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

vec3 sky(vec3 d,float t){float y=max(d.y,0.);
 vec3 c=mix(vec3(.035,.10,.16),vec3(.008,.014,.045),pow(y,.5));
 c+=vec3(.75,.88,1.)*(stars(d,70.,t)+.6*stars(d.zxy,120.,t))*smoothstep(.02,.3,y);
 vec3 sum=vec3(0);float dith=h1(vec3(gl_FragCoord.xy,1.));
 for(int i=0;i<22;i++){float f=(float(i)+dith)/22.;float H=.75+f*.85;vec2 q=d.xz/(y+.10)*H;
  float w=n3(vec3(q*.55,t*.05))*2.4;
  float a=n3(vec3(q.x*.8+w,q.y*.8-w*.6,t*.07));float a2=n3(vec3(q.y*.7-w*.5+9.,q.x*.7+w*.7,t*.06+5.));
  float rid=pow(max(0.,1.-abs(a-.5)*6.5),2.6)+.75*pow(max(0.,1.-abs(a2-.5)*6.5),2.6);
  float ray=.35+.65*n3(vec3(q*9.,t*.6));
  float fade=exp(-f*2.6)*smoothstep(0.,.06,f);
  vec3 col=mix(vec3(.15,1.,.62),vec3(.20,.55,1.),smoothstep(.12,.5,f));col=mix(col,vec3(.78,.28,.95),smoothstep(.42,.95,f));
  sum+=col*rid*ray*fade;}
 c+=sum*.40/(1.+.30*max(sum.g,sum.b))*smoothstep(.0,.16,y);
 return c+vec3(.02,.13,.10)*exp(-y*7.);}
vec3 tone(vec3 c){float l=max(c.r,max(c.g,c.b))*.55+dot(c,vec3(.3,.59,.11))*.45;l=l/(1.+.25*l);vec3 r=l<.30?mix(C0*.10,mix(C0,C1,.35)*.62,l/.30):l<.62?mix(mix(C0,C1,.35)*.62,C1*1.05,(l-.30)/.32):mix(C1*1.05,mix(C2,vec3(1.),.45),min(1.,(l-.62)/.45));return mix(c,r,KK>1.5?0.:KK);}

void main() {
    vec3 d = normalize(skyDir);
    vec3 c = tone(max(sky(d, T), 0.0));
    vec3 hz = mix(vec3(.10,.42,.36), mix(C1, C2, 0.3) * (KK > 1.5 ? 1.0 : 0.55), min(KK, 1.0));
    c = mix(c, hz * (KK > 1.5 ? 0.80 : 0.45), smoothstep(0.01, KK > 1.5 ? -0.20 : -0.06, d.y));
    c = c / (1.0 + max(0.0, max(c.r, max(c.g, c.b)) - 1.0) * 0.6);
    c += (h1(vec3(gl_FragCoord.xy, 7.0)) - 0.5) / 255.0;
    fragColor = vec4(c, ColorModulator.z);
}
