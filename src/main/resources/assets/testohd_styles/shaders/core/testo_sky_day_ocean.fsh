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

const vec3 SEED=vec3(58.,14.,2.);const vec4 HOLE=vec4(0.,-1.,0.,2.);
/* cloud layer: flat base, billowy tops. h = 0..1 through the layer; SEED moves every sky to its own clouds */
float big(vec3 q){return n3(q*vec3(1.05,1.05,.6)+SEED)*.60+n3(q*vec3(2.5,2.5,1.5)+SEED+5.)*.40;}
float shape(vec3 p,float h,float t,float cov){vec3 q=vec3(p.x+t*.016,p.z+t*.006,h*1.1);float b=big(q);
 float top=smoothstep(cov-.04,cov+.24,b);return (b-cov)*3.2-max(0.,h-top)*1.9-smoothstep(.10,0.,h)*.5;}
float DET=1.;
float dens(vec3 p,float h,float t,float cov){float s=shape(p,h,t,cov);if(s<-.62)return 0.;vec3 q=vec3(p.x+t*.016,p.z+t*.006,h*1.1);
 float w=1.-abs(n3(q*vec3(5.2,5.2,4.4)+vec3(0.,1.,t*.015))*2.-1.);w=w*.52+(1.-abs(n3(q*vec3(11.5,11.5,9.5)+3.)*2.-1.))*.30+mix(.5,n3(q*vec3(25.,25.,21.)+7.),DET)*.18;
 return clamp((s+(w-.56)*1.35)*2.4,0.,1.);}
vec4 clouds(vec3 d,float t,vec3 sd,vec3 lit,vec3 shade,vec3 rim,float cov,float dith){
 if(d.y<.02)return vec4(0.);DET=smoothstep(.05,.30,d.y);float tr=1.;vec3 c=vec3(0.);float mu=max(0.,dot(d,sd));float sil=pow(mu,9.)*.26+pow(mu,50.)*.40;
 cov+=.13*smoothstep(.22,.75,d.y)+.22*smoothstep(HOLE.w-.10,HOLE.w+.03,dot(d,normalize(HOLE.xyz)));vec3 toSun=normalize(vec3(sd.x*.6,1.,sd.z*.25));float lo=0.;
 for(int i=0;i<28;i++){float h=(float(i)+dith*.9)/28.;vec3 p=d*((1.+h*.85)/(d.y+.10));float a=dens(p,h,t,cov);if(a<.01)continue;
  float o=clamp(shape(p+toSun*.10,min(1.,h+.17),t,cov)*1.5+.35,0.,1.)+clamp(shape(p+toSun*.24,min(1.,h+.40),t,cov)*1.5+.2,0.,1.)*.8;
  float light=exp(-o*1.15)*(.62+.38*h)+.20*h;light=clamp(light*1.15+(1.-a)*.34,0.,1.);
  vec3 cc=mix(shade,lit,smoothstep(.02,.80,light));cc+=rim*sil*(.25+light)*(1.-a*.5);
  float al=1.-exp(-a*.58);c+=cc*al*tr;tr*=1.-al;if(tr<.02)break;}
 float far=smoothstep(.022,.13,d.y);return vec4(c*far,(1.-tr)*far);}
/* soft sun with corona */
vec3 sun(vec3 d,vec3 sd,float size,vec3 core,vec3 glow){float a=acos(clamp(dot(d,sd),-1.,1.));
 return core*smoothstep(size*1.06,size*.90,a)*1.6+glow*(exp(-a/size*.95)*.60+exp(-a*3.4)*.17+exp(-a*1.2)*.07);}
float shafts(vec3 d,vec3 sd,float t){vec3 m=tang(d,sd);if(m.z<=0.)return 0.;float r=length(m.xy),a=atan(m.y,m.x);
 float s=n3(vec3(cos(a+t*.012)*7.,sin(a+t*.012)*7.,t*.05))*n3(vec3(cos(a-t*.009)*17.,sin(a-t*.009)*17.,3.));return pow(s,1.5)*exp(-r*1.25)*smoothstep(.02,.22,r);}
vec3 base(vec3 d,vec3 sd,vec3 zen,vec3 mid,vec3 hor){float y=max(d.y,0.);vec3 c=mix(hor,mid,1.-exp(-y*6.5));c=mix(c,zen,smoothstep(.16,1.,y));
 float m=max(0.,dot(d,sd));return c+hor*pow(m,5.)*.09*(1.-y);}
float cirrus(vec3 d,float t){float y=max(d.y,0.);vec2 u=d.xz/(y+.20);u=rot(.5)*u;float w=fb3(vec3(u*.6,t*.01));float a=fbm(vec3(u.x*.55+w*1.6+t*.01,u.y*3.4+w*2.,1.));return smoothstep(.48,.86,a)*smoothstep(.03,.25,y);}
/* a ball in the sky with day light on it, returns rgb + alpha */
vec4 planet(vec3 d,vec3 at,float R0,vec3 sd,vec3 a,vec3 b,float seed){vec3 m=tang(d,at);if(m.z<=0.)return vec4(0.);vec2 p=m.xy/R0;float r=length(p);if(r>1.05)return vec4(0.);
 float z=sqrt(max(0.,1.-r*r));vec3 u=normalize(cross(vec3(0,1,0),at)),v=cross(at,u);vec3 n=normalize(u*p.x+v*p.y-at*z);
 float band=fb3(vec3(p.y*5.+fb3(vec3(p*2.4,seed))*1.8,p.x*.8,seed));vec3 c=mix(a,b,smoothstep(.25,.75,band));
 float l=max(0.,dot(n,normalize(sd-at*.55)));float al=smoothstep(1.02,.975,r);return vec4(c*(.42+.95*l)+b*pow(1.-z,2.5)*.45,al*(.80+.20*smoothstep(.0,.35,l)));}

vec3 sky(vec3 d,float t){vec3 sd=normalize(vec3(-.35,.44,1.));float y=max(d.y,0.);float dith=fract(52.9829189*fract(dot(gl_FragCoord.xy,vec2(.06711056,.00583715))));
 vec3 zen=C0*.85+C1*.18,mid=mix(C1,C2,.20),hor=mix(C2,vec3(.92,1.,.98),.50),warm=mix(C2,vec3(1.,.97,.85),.65);
 vec3 c=base(d,sd,zen,mid,hor);
 /* water light plays over the sky, whales far away */
 {vec2 u=d.xz/(y+.30);vec2 q=u*3.6+.35*vec2(sin(t*.5+u.y*3.),cos(t*.43+u.x*3.));float a=caus(q,t),b=caus(q*1.63+5.,t*1.2);c+=mix(C2,vec3(1.),.5)*(pow(a,4.)*.55+pow(b,5.)*.30)*smoothstep(.10,.80,y)*.75;
  for(int i=0;i<3;i++){float K=float(i);float aa=mod(t*.010+K*.62,2.2)-1.1+.15;vec3 m=tang(d,normalize(vec3(aa,.34+.13*K,1.)));if(m.z<=0.)continue;float s=.17-.045*K;vec2 p=m.xy/s;p.y-=.10*sin(t*.5+K);p.y+=.16*sin(p.x*1.9-t*1.1+K)*smoothstep(.1,-1.2,p.x);
   float bo=length(vec2((p.x-.10)*.72,p.y*(2.6+1.3*smoothstep(.2,-1.,p.x))))-.62;bo=max(bo,-p.x-1.0);float ta=max(abs(p.y)-(.06+.55*max(0.,-p.x-.92)),max(-p.x-1.36,p.x+.86));ta=max(ta,-(abs(p.y)*.9-(-p.x-1.18)));vec2 f=rot(.75)*(p-vec2(.10,-.22));float fi=length(f*vec2(1.6,5.))-.62;
   float w=min(min(bo,ta),fi);float al=smoothstep(.05,-.03,w)*(.62-.13*K);c=mix(c,mix(mix(C0,C1,.55),mix(C1,C2,.75),smoothstep(-.10,-.34,p.y)),al);}} float ci=cirrus(d,t);c=mix(c,mix(vec3(1.),C2,.25),ci*.20);c+=sun(d,sd,.048,vec3(1.,.98,.92),warm);c+=warm*shafts(d,sd,t)*.65;
 vec4 k=clouds(d,t,sd,mix(vec3(1.),C2,.14)*1.05,mix(mix(C0,C1,.72),C2,.34),warm,.55,dith);c=c*(1.-k.a)+k.rgb;
 for(int k0=0;k0<3;k0++){float K=float(k0),N=60.+K*28.;vec4 p=cell(d,N,vec2(.25*sin(t*.2+K),-t*(.30-.06*K)),K+21.);float r=length(p.xy-(p.zw-.5)*.5);float R0=.05+.09*p.z;c+=vec3(1.)*step(.87,p.w)*(smoothstep(.022,.0,abs(r-R0))*.55+smoothstep(.05,0.,length(p.xy-(p.zw-.5)*.5-vec2(-.3,.3)*R0))*.30);}
 c=max(c,0.);float pk=max(c.r,max(c.g,c.b));c*=pk>.8?(.8+.24*(1.-exp(-(pk-.8)/.24)))/pk:1.;c=mix(c,vec3(1.,.995,.97),smoothstep(1.15,2.1,pk)*.9);return c;}
vec3 tone(vec3 c){float l=max(c.r,max(c.g,c.b))*.55+dot(c,vec3(.3,.59,.11))*.45;l=l/(1.+.25*l);vec3 r=l<.30?mix(C0*.10,mix(C0,C1,.35)*.62,l/.30):l<.62?mix(mix(C0,C1,.35)*.62,C1*1.05,(l-.30)/.32):mix(C1*1.05,mix(C2,vec3(1.),.45),min(1.,(l-.62)/.45));return mix(c,r,KK>1.5?0.:KK);}

void main() {
    vec3 d = normalize(skyDir);
    vec3 c = tone(max(sky(d, T), 0.0));
    vec3 hz = mix(vec3(.5), mix(C1, C2, 0.3) * (KK > 1.5 ? 1.0 : 0.55), min(KK, 1.0));
    c = mix(c, hz * (KK > 1.5 ? 0.80 : 0.45), smoothstep(0.01, KK > 1.5 ? -0.20 : -0.06, d.y));
    c = c / (1.0 + max(0.0, max(c.r, max(c.g, c.b)) - 1.0) * 0.6);
    c += (h1(vec3(gl_FragCoord.xy, 7.0)) - 0.5) / 255.0;
    fragColor = vec4(c, ColorModulator.z);
}
