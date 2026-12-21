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

float bolt(vec2 p,float s){float x=0.,a=.16;float y=p.y*3.;for(int i=0;i<4;i++){x+=a*(n3(vec3(y,s,float(i)*7.))-.5)*2.;y*=2.1;a*=.52;}return abs(p.x-x);}
vec3 sky(vec3 d,float t){float y=max(d.y,0.);vec2 u=d.xz/(y+.24);vec3 p=vec3(u*.8+vec2(t*.03,t*.014),t*.03);
 float w=fb3(p*1.4);float n=fbm(p*1.7+w*1.7);vec3 c=mix(vec3(.30,.32,.56),vec3(.085,.09,.20),smoothstep(0.,.7,y))*(.25+2.1*n*n*1.6);
 float r0=length(u),sw=.5+.5*sin(atan(d.z,d.x)*3.+log(r0+.2)*4.-t*.35+n*4.);c+=vec3(.16,.17,.42)*sw*smoothstep(.45,1.,d.y)*.8;c+=vec3(.36,.40,.85)*exp(-y*8.)*.42;
 for(int k=0;k<3;k++){float K=float(k),per=1.7+K*.9,id=floor(t/per+K*.37),f=fract(t/per+K*.37)*per;vec3 r=h3(vec3(id,K,9.));float fl=exp(-f*4.5)+.75*exp(-pow((f-.18)*13.,2.))+.5*exp(-pow((f-.38)*13.,2.));if(fl<.01)continue;
  float aa=(r.x-.5)*2.2+(k==2?3.14:0.);vec3 q=tang(d,normalize(vec3(sin(aa),.36,cos(aa))));if(q.z<=0.)continue;
  vec2 v=q.xy;float top=smoothstep(.46,.30,v.y)*smoothstep(-.42,-.36,v.y);float b=bolt(v,id*3.1+K);c+=vec3(.80,.85,1.)*(smoothstep(.007,.0,b)*1.6+exp(-b*26.)*.5)*top*fl;
  vec2 v2=v-vec2(0.,.02);v2=rot(.55*(r.y>.5?1.:-1.))*v2;float b2=bolt(v2,id*5.7+K+2.);c+=vec3(.7,.78,1.)*(smoothstep(.0045,.0,b2)+exp(-b2*40.)*.25)*smoothstep(.10,.0,v2.y)*smoothstep(-.30,-.22,v2.y)*fl;
  c+=vec3(.55,.60,1.)*fl*exp(-length(v-vec2(0.,.30))*3.2)*(.25+1.3*n);}
 for(int k=0;k<2;k++){float K=float(k);vec4 q=cell(d,150.+K*70.,vec2(t*2.,t*(26.-K*6.)),K+41.);c+=vec3(.5,.55,.8)*step(.80,q.w)*smoothstep(.05,.0,abs(q.x-(q.z-.5)*.7))*.10*smoothstep(.9,.3,d.y);}
 return c;}
vec3 tone(vec3 c){float l=max(c.r,max(c.g,c.b))*.55+dot(c,vec3(.3,.59,.11))*.45;l=l/(1.+.25*l);vec3 r=l<.30?mix(C0*.10,mix(C0,C1,.35)*.62,l/.30):l<.62?mix(mix(C0,C1,.35)*.62,C1*1.05,(l-.30)/.32):mix(C1*1.05,mix(C2,vec3(1.),.45),min(1.,(l-.62)/.45));return mix(c,r,KK>1.5?0.:KK);}

void main() {
    vec3 d = normalize(skyDir);
    vec3 c = tone(max(sky(d, T), 0.0));
    vec3 hz = mix(vec3(.14,.15,.32), mix(C1, C2, 0.3) * (KK > 1.5 ? 1.0 : 0.55), min(KK, 1.0));
    c = mix(c, hz * (KK > 1.5 ? 0.80 : 0.45), smoothstep(0.01, KK > 1.5 ? -0.20 : -0.06, d.y));
    c = c / (1.0 + max(0.0, max(c.r, max(c.g, c.b)) - 1.0) * 0.6);
    c += (h1(vec3(gl_FragCoord.xy, 7.0)) - 0.5) / 255.0;
    fragColor = vec4(c, ColorModulator.z);
}
