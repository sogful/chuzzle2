info {starrynight}
globals
{
    mat2 spin = mat2(0.8,0.6,-0.6,0.8);
}

float randomcell(vec2 cell)
{
    vec3 p=fract(vec3(cell.x,cell.y,cell.x)*vec3(.1031,.1030,.0973));
    p+=dot(p,p.yzx+33.33);
    return fract((p.x+p.y)*p.z);
}

float layer(vec2 uv, float time)
{
    float depth=fract(time);
    vec2 grid=uv*(10.-9.5*depth);
    float seed=randomcell(floor(grid));
    vec2 delta=fract(grid)-(.16+.68*vec2(seed,fract(seed*34.)));
    float radius=dot(delta,delta);
    float glow=.0011/max(radius,.0001);
    float rays=max(0.,1.-abs(delta.x*delta.y)*1000.);
    float size=fract(seed*212.88);
    float light=glow+rays*max(0.,size*10.-9.)*.6;
    return light*size*.5*depth*(1.-smoothstep(.9,1.,depth))*(1.-smoothstep(.004,.022,radius));
}

float clouds(vec2 p)
{
    float t=gG.shaderdata.y*.05;
    p=p*gG.shaderdata1.x+gG.shaderdata1.yz;
    vec2 a=sin(p*4.+t);
    vec2 b=sin((spin*p)*9.+a*2.-t);
    vec2 c=fract(p*3.+b*.27);
    float haze=dot(a,vec2(.35,.25))+dot(b,vec2(.19,.17))+dot(c*(1.-c)-.16,vec2(.35,.25));
    return .025+.28*smoothstep(-.52,.8,haze);
}

psmain()
{
    vec2 uv=vertex.mUV;
    float t=gG.shaderdata.x;
    float stars=layer(uv,t)+layer(uv,t+.5);
    float light=clouds(uv*2.)+sqrt(stars*sqrt(stars));
    pixel=vec4(light,light,light,1.);
}
