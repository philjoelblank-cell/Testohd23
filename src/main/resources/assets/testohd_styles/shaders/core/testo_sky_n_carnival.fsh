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
void m(inout vec3 c,vec3 d,float t){vec3 q=tang(d,dir(0.,v(2.)?.38:.46));if(q.z<=0.)return;vec2 p=q.xy;if(v(0.)){float R0=.46;float r=length(p);float an=t*.28;vec2 u=rot(an)*p;float a=atan(u.y,u.x);float g=ln(r-R0,.006)+ln(r-R0*.88,.004);float s=PI/8.;float sp=ln((mod(a+s*.5,s)-s*.5)*r,.0035)*step(r,R0);c+=mix(MI,LI,.35)*(g+sp*.7)*.8;float n=48.;float i=floor(a/(2.*PI)*n+.5);vec2 b=vec2(cos(i/n*2.*PI),sin(i/n*2.*PI))*R0;float ch=pow(.5+.5*sin(i*.65-t*5.),2.);c+=mix(MI*1.2,LI,step(.5,fract(i*.25)))*exp(-length(u-b)*75.)*(.5+1.8*ch);for(int j=0;j<4;j++){float rr=R0*(.18+.18*float(j));float m2=floor(a/s+.5);vec2 e=vec2(cos(m2*s),sin(m2*s))*rr;c+=LI*exp(-length(u-e)*100.)*(.4+1.4*pow(.5+.5*sin(t*4.-float(j)*1.4+m2),3.));}for(int j=0;j<16;j++){float J=float(j),aa=J*PI/8.-an;vec2 e=vec2(cos(aa),sin(aa))*R0;vec2 o=p-e-vec2(.006*sin(t*2.+J),-.040);float ca=max(length(o*vec2(1.,1.05))-.030,-9.);c=mix(c,mod(J,2.)<.5?mix(MI,LI,.2):mix(LI,vec3(1.),.4),smoothstep(.004,-.003,ca));c+=LI*exp(-length(o)*45.)*.35;}for(int j=-1;j<=1;j+=2)c+=mix(MI,LI,.3)*smoothstep(.009,.004,seg(p,vec2(0.),vec2(.24*float(j),-.74)))*.75;c+=LI*(exp(-r*42.)*1.7+exp(-r*5.)*.18);return;}
 if(v(1.)){p.y-=.12;float to=max(p.y-.24+abs(p.x)*.52,-p.y+.02);float sc=.02+.02*abs(sin(p.x*30.));to=max(p.y-.27+abs(p.x)*.55,-p.y+sc);vec3 k0=mix(MI,mix(LI,vec3(1.),.4),step(.5,fract((p.x/(.29-p.y*.95)*2.5)+t*.35)));c=mix(c,k0*(.55+.5*smoothstep(.0,.25,p.y)),smoothstep(.004,-.004,to));c+=LI*exp(-length(p-vec2(0.,.30))*38.)*1.8;for(int j=0;j<13;j++){float x=-.42+.07*float(j);c+=LI*exp(-length(p-vec2(x,.015))*95.)*(.5+1.6*pow(.5+.5*sin(float(j)*1.2-t*6.),3.));}float ba=max(abs(p.x)-.44,abs(p.y+.44)-.03);c=mix(c,mix(DE,MI,.7),smoothstep(.004,-.004,ba));for(int j=0;j<17;j++){float x=-.42+.0525*float(j);c+=mix(MI,LI,.6)*exp(-length(p-vec2(x,-.44))*95.)*(.4+1.3*step(.5,fract(t*1.5+float(j)*.5)));}for(int j=0;j<8;j++){float J=float(j),aa=t*.7+J*PI/4.;float x=cos(aa)*.36,z=sin(aa);float yy=-.20+.045*sin(t*2.6+J*2.);float w=.6+.4*(.5-.5*z);vec3 kk=(mod(J,2.)<.5?mix(LI,vec3(1.),.5):mix(MI,LI,.35))*(.40+.60*(.5-.5*z));c=mix(c,mix(MI,LI,.6)*(.4+.5*w),ln(p.x-x,.007)*step(p.y,.03)*step(-.42,p.y));vec2 o=(p-vec2(x,yy))/(.085*w);o.x*=sin(aa)>0.?1.:-1.;float h=length(o*vec2(.95,1.9))-.62;h=min(h,length((rot(-.65)*(o-vec2(.62,.36)))*vec2(1.7,1.))-.34);h=min(h,length((o-vec2(.86,.56))*vec2(1.1,2.))-.24);float lg=min(abs(o.x-.42-.1*sin(t*5.+J)),abs(o.x+.42+.1*sin(t*5.+J)));h=min(h,max(lg-.08,abs(o.y+.48)-.38));h=min(h,length((o-vec2(-.75,.02))*vec2(1.3,1.))-.24);c=mix(c,kk,smoothstep(.07,-.04,h));}return;}
 float az=atan(d.x,d.z),el=asin(clamp(d.y,-1.,1.));float h=.34+.17*sin(az*2.3+.6)+.13*sin(az*4.1+2.)+.05*sin(az*9.);float sl=.17*2.3*cos(az*2.3+.6)+.13*4.1*cos(az*4.1+2.);float l=abs(el-h)/sqrt(1.+sl*sl);c+=mix(MI,LI,.4)*(ln(l,.007)+ln(l-.022,.004)*.7);float sx=az*24.;float i=floor(sx+.5);float bh=.34+.17*sin(i/24.*2.3+.6)+.13*sin(i/24.*4.1+2.)+.05*sin(i/24.*9.);c+=LI*exp(-length(vec2((sx-i)/24.,el-bh))*85.)*(.45+1.7*pow(.5+.5*sin(i*.55-t*7.),3.));float pi0=abs(fract(sx*.5+.5)-.5)/12.;c+=MI*ln(pi0,.004)*step(el,h)*step(0.,el)*.55;float br=abs(fract(sx*.5+el*7.)-.5)/12.;c+=MI*ln(br,.0022)*step(el,h)*step(0.,el)*.35;
 for(int k=0;k<2;k++){for(int j=0;j<5;j++){float a=mod(t*(.38+.0*float(k))+float(k)*1.6-float(j)*.052,3.2)-1.6;float y=.34+.17*sin(a*2.3+.6)+.13*sin(a*4.1+2.)+.05*sin(a*9.);float s2=.17*2.3*cos(a*2.3+.6)+.13*4.1*cos(a*4.1+2.)+.45*cos(a*9.);vec2 o=rot(atan(s2,1.))*vec2(az-a,el-y);o=rot(0.)*o;o.y-=.024;float g=max(abs(o.x)-.021,abs(o.y)-.014);c=mix(c,j==0?mix(LI,vec3(1.),.6):mix(MI,LI,.3),smoothstep(.004,-.002,g));c+=LI*exp(-length(o)*60.)*.35;}}}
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
