#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};

// Testo live sky (made by work/sky): moving clouds, sun or moon, planets, lightning.
// ColorModulator = (seconds, -, alpha, -), TextureMat = (three packed colours, lightning), A, B, C; ModelOffset = rest of D
vec3 C0 = vec3(0.0), C1 = vec3(0.0), C2 = vec3(0.0);
vec4 A = vec4(0.0), B = vec4(0.0), C = vec4(0.0), D = vec4(0.0);

layout(location = 0) in vec3 skyDir;
layout(location = 0) out vec4 fragColor;

#define PI 3.14159265
float h1(vec3 p){p=fract(p*vec3(.1031,.1030,.0973));p+=dot(p,p.yxz+33.33);return fract((p.x+p.y)*p.z);}
vec3 h3(vec3 p){return vec3(h1(p),h1(p+17.3),h1(p+41.7));}
float n3(vec3 p){vec3 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);
 return mix(mix(mix(h1(i),h1(i+vec3(1,0,0)),f.x),mix(h1(i+vec3(0,1,0)),h1(i+vec3(1,1,0)),f.x),f.y),
 mix(mix(h1(i+vec3(0,0,1)),h1(i+vec3(1,0,1)),f.x),mix(h1(i+vec3(0,1,1)),h1(i+vec3(1,1,1)),f.x),f.y),f.z);}
/* smooth noise for the bend of the clouds */
float nc(vec3 p){vec3 i=floor(p),f=fract(p);f=f*f*f*(f*(f*6.-15.)+10.);
 return mix(mix(mix(h1(i),h1(i+vec3(1,0,0)),f.x),mix(h1(i+vec3(0,1,0)),h1(i+vec3(1,1,0)),f.x),f.y),
 mix(mix(h1(i+vec3(0,0,1)),h1(i+vec3(1,0,1)),f.x),mix(h1(i+vec3(0,1,1)),h1(i+vec3(1,1,1)),f.x),f.y),f.z);}
const mat2 R1=mat2(.8253,.5646,-.5646,.8253),R2=mat2(-.3233,.9463,-.9463,-.3233),R3=mat2(-.8569,.5155,-.5155,-.8569);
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

float DET=1.;vec3 WI=vec3(0.);mat2 WR=mat2(1.);
vec3 dir(float az,float el){return vec3(sin(az)*cos(el),sin(el),cos(az)*cos(el));}
/* cloud layer: flat base, billowy tops. h = 0..1 through the layer. Size, stretch and thickness make every sky its own */
vec3 wq(vec3 p,float h){vec2 u=WR*(p.xz*A.y);u.y*=A.z;u.x/=sqrt(A.z);return vec3(u.x+WI.x,u.y+WI.y,h*1.1);}
/* a slow bend of the cloud field: without it the clouds followed the grid of the noise (straight, square edges overhead) */
vec2 bend(vec3 q){return vec2(nc(q*vec3(.7,.7,.4)+vec3(17.,3.,WI.z*.6)),nc(q*vec3(.7,.7,.4)+vec3(-9.,41.,WI.z*.6)))-.5;}
float big(vec3 q){vec3 s=vec3(A.x*3.7,A.x*1.3,2.);q.xy+=bend(q)*1.2;return n3(q*vec3(1.05,1.05,.6)+s+vec3(0.,0.,WI.z))*.60+n3(vec3(R1*q.xy,q.z)*vec3(2.5,2.5,1.5)+s+vec3(5.,5.,5.+WI.z*1.6))*.40;}
float shape(vec3 p,float h,float cov){float b=big(wq(p,h));float top=smoothstep(cov-.04,cov+.24,b);return (b-cov)*3.2-max(0.,h-top)*1.9-smoothstep(.10,0.,h)*.5;}
float dens(vec3 p,float h,float cov){float s=shape(p,h,cov);if(s<-.62)return 0.;vec3 q=wq(p,h);
 float w=1.-abs(n3(vec3(R2*q.xy,q.z)*vec3(5.2,5.2,4.4)+vec3(0.,1.,WI.z*2.4))*2.-1.);w=w*.52+(1.-abs(n3(vec3(R3*q.xy,q.z)*vec3(11.5,11.5,9.5)+vec3(3.,3.,WI.z*4.))*2.-1.))*.30+mix(.5,n3(vec3(R1*q.xy,q.z)*vec3(25.,25.,21.)+7.),DET)*.18;return clamp((s+(w-.56)*1.35)*2.4,0.,1.);}
#ifndef CLEAR
#define CLEAR .13
#endif
vec4 clouds(vec3 d,vec3 sd,vec3 lit,vec3 shade,vec3 rim,float cov,float dith){
 if(d.y<.02)return vec4(0.);DET=smoothstep(.05,.30,d.y);float tr=1.;vec3 c=vec3(0.);float mu=max(0.,dot(d,sd));float sil=pow(mu,9.)*.30+pow(mu,50.)*.55;cov+=.13*smoothstep(.22,.75,d.y)+CLEAR*smoothstep(cos(max(.10,C.x*2.6)+.16),cos(max(.05,C.x*1.2)),mu);if(C.y>.5&&C.y<3.5||C.y>4.5)cov+=CLEAR*.85*smoothstep(cos(D.x*1.5+.16),cos(D.x*.8),dot(d,dir(C.z,C.w)));
 vec3 toSun=normalize(vec3(sd.x*.6,1.,sd.z*.25));float TH=mix(1.,.30,smoothstep(.35,.90,d.y));for(int i=0;i<16;i++){float h=(float(i)+dith*.95)/16.;vec3 p=d*((1.+h*.85*B.x*TH)/(d.y+.10));float a=dens(p,h,cov);if(a<.01)continue;
  float o=clamp(shape(p+toSun*.10,min(1.,h+.17),cov)*1.5+.35,0.,1.)+clamp(shape(p+toSun*.24,min(1.,h+.40),cov)*1.5+.2,0.,1.)*.8;float l=exp(-o*1.15)*(.62+.38*h)+.20*h;l=clamp(l*1.15+(1.-a)*.34,0.,1.);
  vec3 cc=mix(shade,lit,smoothstep(.02,.80,l));cc+=rim*sil*(.25+l)*(1.-a*.5);float al=1.-exp(-a*.98);c+=cc*al*tr;tr*=1.-al;if(tr<.02)break;}
 float far=smoothstep(.022,.13,d.y);return vec4(c*far,(1.-tr)*far);}
/* thin high clouds drifting above */
float cirrus(vec3 d,float t){float y=max(d.y,0.);vec2 u=WR*(d.xz/(y+.20));u.x+=t*.030*B.y;float w=fb3(vec3(u*.6+A.x,t*.02));float a=fbm(vec3(u.x*.55+w*1.6,u.y*3.4+w*2.,A.x));return smoothstep(.48,.86,a)*smoothstep(.03,.25,y);}
float craters(vec2 p,float n,float s){vec2 u=p*n,i=floor(u),f=u-i;float r=0.;for(int y=-1;y<=1;y++)for(int x=-1;x<=1;x++){vec2 o=vec2(float(x),float(y));vec3 h=h3(vec3(i+o,s));float R0=.10+.30*h.z*h.z;float l=length(o+.2+.6*h.xy-f)/R0;r+=(smoothstep(1.25,1.,l)*smoothstep(.70,1.,l)*.55-smoothstep(1.,.55,l)*.45)*step(.35,h.x);}return r;}
/* a real looking moon or planet: rgb + alpha. k = kind of surface, l = light from (x,y) and its height */
vec4 globe(vec2 p,vec3 l,vec3 a,vec3 b,vec3 hi,float k,float s,float spin,float amb){float r=length(p);if(r>1.04)return vec4(0.);float z=sqrt(max(0.,1.-r*r));vec3 n=vec3(p,z);vec2 m=p*(1.+.28*(1.-z))+vec2(spin,0.);float tx,cr=0.;vec3 c;
 if(k<.5){tx=fbm(vec3(m*1.9+s,s));cr=craters(m,3.2,s)+.7*craters(m+.37,7.5,s+3.);c=mix(b,a,smoothstep(.40,.62,tx))*(1.+cr*.38);}
 else if(k<1.5){float w=fb3(vec3(m.x*1.3,m.y*3.2,s))*1.5;tx=fb3(vec3(m.x*.35,m.y*6.5+w,s+3.));c=mix(a,b,smoothstep(.28,.70,tx));c=mix(c,hi,smoothstep(.62,.82,fb3(vec3(m.x*.8+2.,m.y*11.+w*2.,s)))*.55);vec2 e=(m-vec2(.25+spin*.0,-.32))*vec2(2.2,4.6);c=mix(c,hi,exp(-dot(e,e)*2.2)*.6);}
 else if(k<2.5){tx=fbm(vec3(m*2.3+s,s*.7));float la=smoothstep(.50,.56,tx);c=mix(a*.85,b*(.75+.6*fb3(vec3(m*7.,s))),la);float cl=fbm(vec3(m*vec2(2.,3.6)+vec2(spin*.6,0.)+9.,s));c=mix(c,hi,smoothstep(.50,.70,cl)*.85);}
 else{tx=fbm(vec3(m*2.8+s,s));float ck=pow(max(0.,1.-abs(tx-.5)*10.),2.);c=mix(b,a,smoothstep(.35,.7,fbm(vec3(m*4.,s+4.))));c=mix(c,hi,ck*.7);cr=craters(m+.2,5.,s);c*=1.+cr*.25;}
 float li=smoothstep(-.06,.55,dot(n,normalize(l))+cr*.05);vec3 o=c*(amb+(1.08-amb)*li)*(.72+.28*z);o+=hi*pow(1.-z,3.5)*li*.40;return vec4(o,smoothstep(1.012,.985,r));}
/* planets of a pack: kinds 1 ringed, 2 alone, 3 with a small moon, 4 giant on the horizon, 5 pair, 6 thin ring steep */
void planets(inout vec3 c,vec3 d,float t,vec3 sd,vec3 a,vec3 b,vec3 hi,float amb){float k=C.y;if(k<.5)return;vec3 c0=c,at=dir(C.z+.010*sin(t*.05),C.w);vec3 q=tang(d,at);if(q.z<=0.||d.y<-.01)return;float R0=D.x;vec3 ld=vec3(dot(sd,normalize(cross(vec3(0.,1.,0.),at))),dot(sd-at,vec3(0.,1.,0.)),.42);ld.xy=normalize(ld.xy+1e-4)*.95;vec2 p=q.xy/R0;float sp=t*.012;
 if(k<1.5||k>5.5){vec2 u=rot(k<1.5?.42:-1.05)*p;float f=k<1.5?4.4:3.0;float r=length(u),e=length(vec2(u.x,u.y*f));float ri=k<1.5?smoothstep(1.28,1.36,e)*smoothstep(2.35,2.2,e)*(.35+.65*n3(vec3(e*15.,1.,A.x)))*(1.-.75*smoothstep(.05,.0,abs(e-1.82))):(smoothstep(1.45,1.49,e)*smoothstep(1.72,1.68,e)*.8+smoothstep(1.80,1.82,e)*smoothstep(1.92,1.90,e)*.55);vec3 rc=mix(hi,b,.25)*(amb*.6+.62);float bh=step(0.,u.y);c=mix(c,rc,ri*bh*.80);vec3 l2=vec3((k<1.5?rot(.42):rot(-1.05))*ld.xy,ld.z);vec4 g=globe(u,l2,a,b,hi,D.y,A.x,sp,amb);g.rgb=max(g.rgb,c*.62);c=mix(c,g.rgb,g.a);c=mix(c,rc,ri*(1.-bh)*.80);}
 else{vec4 g=globe(p,ld,a,b,hi,D.y,A.x,sp,amb);g.rgb=max(g.rgb,c*.62);c+=hi*exp(-max(0.,length(p)-1.)*7.)*.10*step(1.,length(p));c=mix(c,g.rgb,g.a);}
 if(k>2.5&&k<3.5||k>4.5&&k<5.5){float two=step(4.5,k);vec3 m=tang(d,dir(C.z+(two>.5?-.62:R0*1.9)*(sin(A.x*7.)>0.?1.:-1.),C.w+(two>.5?.10*sin(A.x*3.):R0*.9*cos(A.x*5.)+.05)));if(m.z>0.){vec4 g=globe(m.xy/(R0*(two>.5?.58:.24)),ld,mix(a,hi,.35),b,hi,two>.5?mod(D.y+1.,4.):0.,A.x+4.,sp*1.6,amb);g.rgb=max(g.rgb,c*.62);c=mix(c,g.rgb,g.a);}}c=mix(c0,c,smoothstep(.0,.17,d.y));}
float bo(vec2 p,float s){float x=0.,a=.17,y=p.y*3.;for(int i=0;i<4;i++){x+=a*(n3(vec3(y,s,float(i)*7.))-.5)*2.;y*=2.1;a*=.52;}return abs(p.x-x);}
/* lightning: bolts and light inside the clouds */
void flash(inout vec3 c,vec3 d,float t,vec3 li,float ca){for(int k=0;k<3;k++){float K=float(k),per=2.6+K*1.7,id=floor(t/per+K*.37),f=fract(t/per+K*.37)*per;vec3 r=h3(vec3(id,K,9.+A.x));float fl=exp(-f*5.)+.75*exp(-pow((f-.18)*13.,2.))+.5*exp(-pow((f-.38)*13.,2.));if(fl<.01)continue;vec3 q=tang(d,dir((r.x-.5)*2.3+(k==2?3.14:0.),.36));if(q.z<=0.)continue;vec2 p=q.xy;float top=smoothstep(.44,.26,p.y)*smoothstep(-.46,-.36,p.y);float b=bo(p,id*3.1+K);if(r.z>.35){c+=mix(li,vec3(1.),.6)*(smoothstep(.007,.0,b)*1.6+exp(-b*28.)*.42)*top*fl;vec2 v2=rot(.55*(r.y>.5?1.:-1.))*(p-vec2(0.,.02));float b2=bo(v2,id*5.7+K+2.);c+=li*(smoothstep(.0045,.0,b2)+exp(-b2*40.)*.22)*smoothstep(.10,.0,v2.y)*smoothstep(-.30,-.22,v2.y)*fl;}c+=li*fl*exp(-length((p-vec2(0.,.22))*vec2(.7,1.))*3.4)*(.18+.75*ca);}}
void setup(float t){WR=rot(A.z>1.4?sin(A.x*9.)*.32:A.x*2.4);float w=t*.055*B.y;WI=vec3(w,w*.22,t*.016);}

float shafts(vec3 d,vec3 sd,float t){vec3 m=tang(d,sd);if(m.z<=0.)return 0.;float r=length(m.xy),a=atan(m.y,m.x);float s=n3(vec3(cos(a+t*.03)*7.,sin(a+t*.03)*7.,t*.12+A.x))*n3(vec3(cos(a-t*.02)*17.,sin(a-t*.02)*17.,3.+t*.1));return pow(s,1.5)*exp(-r*1.25)*smoothstep(.02,.22,r);}
vec3 sky(vec3 d,float t){setup(t);float y=max(d.y,0.);float dith=fract(52.9829189*fract(dot(gl_FragCoord.xy,vec2(.06711056,.00583715))));vec3 sd=dir(B.z,B.w);
 vec3 zen=C0*.80+C1*.12,mid=mix(C1,C2,.12),hor=mix(C2,vec3(1.,.97,.92),.34),warm=mix(C2,vec3(1.,.93,.78),.72);
 vec3 c=mix(hor,mid,1.-exp(-y*6.5));c=mix(c,zen,smoothstep(.16,1.,y));c+=hor*pow(max(0.,dot(d,sd)),5.)*.09*(1.-y);c*=mix(1.,.62,D.z);
 planets(c,d,t,sd,mix(C0,C1,.60),mix(C1,C2,.62),mix(C2,vec3(1.),.45),.34);
 float ci=cirrus(d,t);c=mix(c,mix(vec3(1.),C2,.25),ci*(.22+.30*fract(A.x*.37)));
 float a=acos(clamp(dot(d,sd),-1.,1.)),S=C.x;c+=vec3(1.,.98,.92)*smoothstep(S*1.06,S*.90,a)*1.6+warm*(exp(-a/S*.95)*.60+exp(-a*3.4)*.17+exp(-a*1.2)*.07);c+=warm*shafts(d,sd,t)*(.25+.55*fract(A.x*.61));
 vec3 lit=mix(vec3(1.),C2,.14)*1.05,sh=mix(mix(C0,C1,.72),C2,.34);sh=mix(sh,mix(C0,C1,.45)*.80,D.z*.75);lit*=1.-.16*D.z;
 vec4 k=clouds(d,sd,lit,sh,warm,A.w,dith);c=c*(1.-k.a)+k.rgb;if(D.z>.5)flash(c,d,t,mix(C2,vec3(1.),.5)*.8,k.a);
 c=max(c,0.);float pk=max(c.r,max(c.g,c.b));c*=pk>.8?(.8+.24*(1.-exp(-(pk-.8)/.24)))/pk:1.;return mix(c,vec3(1.,.995,.97),smoothstep(1.15,2.1,pk)*.9);}
vec3 unpack(float v) {
    return vec3(floor(v / 65536.0), mod(floor(v / 256.0), 256.0), mod(v, 256.0)) / 255.0;
}

/* the weather of the game in the sky's own colours: w.x rain (calmer, darker), w.y snow (bright haze), w.z lightning */
vec3 weather(vec3 c, vec3 d, vec3 w, vec3 deep, vec3 main, vec3 light) {
    if (w.x + w.y + w.z < 0.001) return c;
    float pk = max(c.r, max(c.g, c.b)); // behind rain clouds the sun and the moons lose their bright disc
    c *= mix(1.0, 1.0 / (1.0 + max(0.0, pk - 0.4) * 2.0), clamp(max(w.x, w.y * 0.6), 0.0, 1.0));
    float l = dot(c, vec3(0.299, 0.587, 0.114));
    vec3 wet = mix(vec3(l), c, 0.5);
    wet = mix(wet, mix(deep, main, 0.25) * (0.35 + 0.9 * l), 0.4) * 0.6;
    c = mix(c, wet, clamp(w.x, 0.0, 1.0));
    vec3 li = mix(light, vec3(1.0), 0.55);
    float l2 = dot(c, vec3(0.299, 0.587, 0.114));
    vec3 haze = mix(vec3(l2), c, 0.55) * 0.72 + li * (0.08 + 0.3 * smoothstep(0.05, 0.6, l2));
    c = mix(c, haze, clamp(w.y, 0.0, 1.0));
    c += mix(light, vec3(1.0), 0.5) * clamp(w.z, 0.0, 1.0) * (0.28 + 0.3 * clamp(d.y, 0.0, 1.0));
    return c;
}

void main() {
    C0 = unpack(TextureMat[0].x);
    C1 = unpack(TextureMat[0].y);
    C2 = unpack(TextureMat[0].z);
    A = TextureMat[1];
    B = TextureMat[2];
    C = TextureMat[3];
    D = vec4(ModelOffset.xy, TextureMat[0].w, ModelOffset.z);
    vec3 d = normalize(skyDir);
    d.x = -d.x;
    vec3 c = max(sky(d, ColorModulator.x), 0.0);
    c = mix(c, mix(C1, C2, 0.3) * 0.80, smoothstep(0.01, -0.20, d.y));
    c = weather(c, d, vec3(ColorModulator.y, fract(ColorModulator.w) / 0.99, floor(ColorModulator.w) / 63.0), C0, C1, C2);
    c = c / (1.0 + max(0.0, max(c.r, max(c.g, c.b)) - 1.0) * 0.6);
    c += (h1(vec3(gl_FragCoord.xy, 7.0)) - 0.5) / 255.0;
    fragColor = vec4(c, ColorModulator.z);
}
