#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};

// Testo live sky (made by work/sky). Puts the two newest dome pictures behind the world.
vec3 C0 = vec3(0.0), C1 = vec3(0.0), C2 = vec3(0.0);
vec4 A = vec4(0.0), B = vec4(0.0), C = vec4(0.0), D = vec4(0.0);

uniform sampler2D Sampler0; // older picture: sky
uniform sampler2D Sampler1; // older picture: clouds
uniform sampler2D Sampler2; // newer picture: sky
uniform sampler2D Sampler3; // newer picture: clouds

layout(location = 0) in vec3 skyDir;
layout(location = 0) out vec4 fragColor;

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
vec3 WI=vec3(0.);mat2 WR=mat2(1.);
vec3 dir(float az,float el){return vec3(sin(az)*cos(el),sin(el),cos(az)*cos(el));}
float bo(vec2 p,float s){float x=0.,a=.17,y=p.y*3.;for(int i=0;i<4;i++){x+=a*(n3(vec3(y,s,float(i)*7.))-.5)*2.;y*=2.1;a*=.52;}return abs(p.x-x);}
void flash(inout vec3 c,vec3 d,float t,vec3 li,float ca){for(int k=0;k<3;k++){float K=float(k),per=2.6+K*1.7,id=floor(t/per+K*.37),f=fract(t/per+K*.37)*per;vec3 r=h3(vec3(id,K,9.+A.x));float fl=exp(-f*5.)+.75*exp(-pow((f-.18)*13.,2.))+.5*exp(-pow((f-.38)*13.,2.));if(fl<.01)continue;vec3 q=tang(d,dir((r.x-.5)*2.3+(k==2?3.14:0.),.36));if(q.z<=0.)continue;vec2 p=q.xy;float top=smoothstep(.44,.26,p.y)*smoothstep(-.46,-.36,p.y);float b=bo(p,id*3.1+K);if(r.z>.35){c+=mix(li,vec3(1.),.6)*(smoothstep(.007,.0,b)*1.6+exp(-b*28.)*.42)*top*fl;vec2 v2=rot(.55*(r.y>.5?1.:-1.))*(p-vec2(0.,.02));float b2=bo(v2,id*5.7+K+2.);c+=li*(smoothstep(.0045,.0,b2)+exp(-b2*40.)*.22)*smoothstep(.10,.0,v2.y)*smoothstep(-.30,-.22,v2.y)*fl;}c+=li*fl*exp(-length((p-vec2(0.,.22))*vec2(.7,1.))*3.4)*(.18+.75*ca);}}
void setup(float t){WR=rot(A.z>1.4?sin(A.x*9.)*.32:A.x*2.4);float w=t*.055*B.y;WI=vec3(w,w*.22,t*.016);}
float shafts(vec3 d,vec3 sd,float t){vec3 m=tang(d,sd);if(m.z<=0.)return 0.;float r=length(m.xy),a=atan(m.y,m.x);float s=n3(vec3(cos(a+t*.03)*7.,sin(a+t*.03)*7.,t*.12+A.x))*n3(vec3(cos(a-t*.02)*17.,sin(a-t*.02)*17.,3.+t*.1));return pow(s,1.5)*exp(-r*1.25)*smoothstep(.02,.22,r);}
vec3 glow(vec3 d,float t,vec3 sd,vec3 warm){vec3 c=vec3(0.);float a=acos(clamp(dot(d,sd),-1.,1.)),S=C.x;c+=warm*(exp(-a/S*.95)*.60+exp(-a*3.4)*.17+exp(-a*1.2)*.07);c+=warm*shafts(d,sd,t)*(.25+.55*fract(A.x*.61));return c;}

vec3 unpack(float v) {
    return vec3(floor(v / 65536.0), mod(floor(v / 256.0), 256.0), mod(v, 256.0)) / 255.0;
}

void params() {
    C0 = unpack(TextureMat[0].x);
    C1 = unpack(TextureMat[0].y);
    C2 = unpack(TextureMat[0].z);
    A = TextureMat[1];
    B = TextureMat[2];
    C = TextureMat[3];
    D = vec4(ModelOffset.xy, TextureMat[0].w, ModelOffset.z);
}

/* where the clouds that are at d now were in a picture that is dt seconds old */
vec3 moved(vec3 d,float dt){float w=dt*.055*B.y;vec2 u=vec2(w*sqrt(A.z),w*.22/A.z);u=(u*WR)/A.y/(1.+.26*B.x);vec2 p=d.xz/(max(d.y,0.)+.10)+u;float n=dot(p,p);float y=(-.1*n+sqrt(max(0.,.01*n*n-(1.+n)*(.01*n-1.))))/(1.+n);return vec3(p.x*(y+.1),y,p.y*(y+.1));}
vec2 domeUv(vec3 d){return .5+d.xz/(1.+max(d.y,0.))*.5*.99;}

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
    params();
    float t = ColorModulator.x, dA = C.y, dB = C.z, mixAB = C.w; // seconds since the older picture, since the newer one, and how far between them
    setup(t);
    vec3 d = normalize(skyDir);
    d.x = -d.x;
    vec3 o = normalize(vec3(d.x, max(d.y, 0.0), d.z));
    vec2 at = domeUv(o);
    vec4 s0 = texture(Sampler0, at), s1 = texture(Sampler2, at);
    vec3 c = mix(s0.rgb / max(s0.a, 0.05), s1.rgb / max(s1.a, 0.05), mixAB);
    vec3 sd = dir(B.z, B.w);
    vec3 warm=mix(C2,vec3(1.,.93,.78),.72);float S=C.x,al=dot(d,sd);if(d.y<0.&&al>0.)c=max(c+glow(d,t,sd,warm)-glow(o,t,sd,warm),0.);if(al>.9){float a=acos(min(al,1.));c+=vec3(1.,.98,.92)*smoothstep(S*1.06,S*.90,a)*1.6;}
    vec4 k = mix(texture(Sampler1, domeUv(moved(o, dA))), texture(Sampler3, domeUv(moved(o, dB))), mixAB);
    k *= smoothstep(0.004, 0.024, d.y);
    c = c * (1.0 - k.a) + k.rgb / 0.5;
    if(D.z>.5)flash(c,o,t,mix(C2,vec3(1.),.5)*.8,k.a);
    c=max(c,0.);float pk=max(c.r,max(c.g,c.b));c*=pk>.8?(.8+.24*(1.-exp(-(pk-.8)/.24)))/pk:1.;c=mix(c,vec3(1.,.995,.97),smoothstep(1.15,2.1,pk)*.9);
    c = mix(c, mix(C1, C2, 0.3) * 0.80, smoothstep(0.01, -0.20, d.y));
    c = weather(c, d, vec3(ColorModulator.y, fract(ColorModulator.w) / 0.99, floor(ColorModulator.w) / 63.0), C0, C1, C2);
    c = c / (1.0 + max(0.0, max(c.r, max(c.g, c.b)) - 1.0) * 0.6);
    c += (h1(vec3(gl_FragCoord.xy, 7.0)) - 0.5) / 255.0;
    fragColor = vec4(c, ColorModulator.z);
}
