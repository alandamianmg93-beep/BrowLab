package com.browlab.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Four independent construction layers in one roll-corrected face plane.
 * All lengths are projected image lengths; the curve is an estimated contour,
 * not a validated hair boundary. No geometric criterion forces a correction. */
final class BrowConstruction {
    static final int AXES=1, LEVELS=2, CROSSES=4, INNER=8, ALL=15;
    static final int NASAL=0, CUPID=1, BOTH=2;
    static final float GOLDEN=.61803399f, TWO_THIRDS=2f/3f;
    enum Kind { CENTRAL, START, BRIDGE, OUTER, LIMBUS, NASAL_TAIL, CUPID_TAIL,
        LOWER_LEVEL, UPPER_LEVEL, ARCH_LEVEL, GOLDEN, TWO_THIRDS, SHORT_X,
        LONG_X, EDGE, TRANSITION, TAIL_LEVEL, SPINE }
    static final class Segment {
        final int group; final Kind kind; final float[] a,b;
        Segment(int group,Kind kind,float[] a,float[] b){this.group=group;this.kind=kind;this.a=a;this.b=b;}
    }
    static final class Points {
        final float[] hu,hl,au,al,tu,tl,tip;
        final float headU,archU,tailU;
        Points(VisagismMapping.Side side,NaturalBrowContour c,VisagismMapping.Plane plane){
            headU=c.u[0]; archU=Math.max(headU,Math.min(c.u[4],VisagismMapping.apex(c,side.eye,plane)[0]));
            tailU=headU+(c.u[4]-headU)*.91f;
            hu=at(side,c,headU,true);hl=at(side,c,headU,false);
            au=at(side,c,archU,true);al=at(side,c,archU,false);
            tu=at(side,c,tailU,true);tl=at(side,c,tailU,false);
            tip=side.point(c.u[4],c.center[4]);
        }
        float[][] six(){return new float[][]{hu,au,tu,hl,al,tl};}
    }
    static final class Result {
        final VisagismMapping.Plane plane;
        final VisagismMapping.Side[] side;
        final NaturalBrowContour[] curve;
        final Points[] points;
        final List<Segment> segments;
        final float[] shortCross,longCross;
        final float canthal,alarGap,headGap,thicknessA,thicknessB,headDelta,upperDelta,archDelta;
        final float[] archFraction,tailLevel;
        Result(VisagismMapping.Plane plane,VisagismMapping.Side[] side,
                NaturalBrowContour[] curve,Points[] points,List<Segment> lines,
                float[] shortCross,float[] longCross){
            this.plane=plane;this.side=side.clone();this.curve=curve.clone();this.points=points;
            segments=lines;this.shortCross=shortCross;this.longCross=longCross;
            canthal=Math.abs(plane.horizontal(new float[]{side[0].eye.x,side[0].eye.y})-
                    plane.horizontal(new float[]{side[1].eye.x,side[1].eye.y}));
            alarGap=Math.abs(plane.horizontal(side[0].point(side[0].alaU,side[0].alaV))-
                    plane.horizontal(side[1].point(side[1].alaU,side[1].alaV)));
            headGap=Math.abs(plane.horizontal(mid(points[0].hu,points[0].hl))-
                    plane.horizontal(mid(points[1].hu,points[1].hl)));
            thicknessA=Math.abs(plane.vertical(points[0].hl)-plane.vertical(points[0].hu));
            thicknessB=Math.abs(plane.vertical(points[1].hl)-plane.vertical(points[1].hu));
            headDelta=plane.vertical(points[1].hl)-plane.vertical(points[0].hl);
            upperDelta=plane.vertical(points[1].hu)-plane.vertical(points[0].hu);
            archDelta=plane.vertical(points[1].au)-plane.vertical(points[0].au);
            archFraction=new float[2];tailLevel=new float[2];
            for(int i=0;i<2;i++){
                archFraction[i]=(points[i].archU-curve[i].headLimit)/(curve[i].u[4]-curve[i].headLimit);
                tailLevel[i]=plane.vertical(points[i].tip)-plane.vertical(points[i].hl);
            }
        }
        boolean calibrated(float mm){return Float.isFinite(mm)&&mm>0&&canthal>1;}
        private String measure(float px,float mm) {
            return calibrated(mm)?String.format(Locale.US,"%.1f mm aprox.",px/canthal*mm):
                    String.format(Locale.US,"%.1f%% del ancho interocular interno",px/canthal*100);
        }
        String report(float referenceMm){
            if(canthal<=1)return "Escala de referencia no evaluable.";
            return "Separación entre verticales nasales: "+measure(alarGap,referenceMm)
                    +"\nSeparación entre los centros de los inicios: "+measure(headGap,referenceMm)
                    +"\nGrosor del inicio A / B: "+measure(thicknessA,referenceMm)+" / "+measure(thicknessB,referenceMm)
                    +"\nDiferencia de nivel inferior A–B: "+measure(Math.abs(headDelta),referenceMm)
                    +"\nDiferencia de nivel superior A–B: "+measure(Math.abs(upperDelta),referenceMm)
                    +"\nDiferencia de altura de arcos: "+measure(Math.abs(archDelta),referenceMm)
                    +String.format(Locale.US,"\nPosiciones del arco A / B: %.1f%% / %.1f%% (áurea: 61.8%%, 2/3: 66.7%%).",archFraction[0]*100,archFraction[1]*100)
                    +"\nCola respecto al inicio A / B: "+level(tailLevel[0],referenceMm)+" / "+level(tailLevel[1],referenceMm)
                    +"\nCruce corto: "+cross(shortCross,referenceMm)+"\nCruce largo: "+cross(longCross,referenceMm)
                    +(calibrated(referenceMm)?"\nEscala proyectada manual: no equivale a medición 3D.":"\nSin referencia física: no se inventan milímetros.");
        }
        private String level(float d,float mm){return measure(Math.abs(d),mm)+(d>0?" por debajo":d<0?" por encima":" al nivel");}
        private String cross(float[] p,float mm){return p==null?"no evaluable":measure(Math.abs(plane.horizontal(p)),mm)+" del eje central";}
    }
    private BrowConstruction(){}
    static float[] mid(float[] a,float[] b){return new float[]{(a[0]+b[0])*.5f,(a[1]+b[1])*.5f};}

    static float edge(NaturalBrowContour c,float u,boolean upper) {
        u=Math.max(c.u[0],Math.min(c.u[4],u));
        int i=0;while(i<3&&u>c.u[i+1])i++;
        float t=(u-c.u[i])/(c.u[i+1]-c.u[i]),z=1-t;
        float[] p=c.segment(i,upper);
        return z*z*z*p[1]+3*z*z*t*p[3]+3*z*t*t*p[5]+t*t*t*p[7];
    }
    static float[] at(VisagismMapping.Side s,NaturalBrowContour c,float u,boolean upper){
        u=Math.max(c.u[0],Math.min(c.u[4],u));return s.point(u,edge(c,u,upper));
    }
    static void add(List<Segment> out,int group,Kind kind,float[] a,float[] b){
        if(VisagismMapping.valid(a)&&VisagismMapping.valid(b)&&Math.hypot(a[0]-b[0],a[1]-b[1])>.01)
            out.add(new Segment(group,kind,a,b));
    }
    static float[] intersect(float[] a,float[] b,float[] c,float[] d){
        float x=b[0]-a[0],y=b[1]-a[1],u=d[0]-c[0],v=d[1]-c[1],den=x*v-y*u;
        if(Math.abs(den)<1e-5f)return null;
        float rx=c[0]-a[0],ry=c[1]-a[1],t=(rx*v-ry*u)/den,s=(rx*y-ry*x)/den;
        if(t<0||t>1||s<0||s>1)return null;
        return new float[]{a[0]+x*t,a[1]+y*t};
    }
    static float[] tailFrom(VisagismMapping.Side r,float[] origin,float targetV){
        if(!VisagismMapping.valid(origin))return null;
        float u=r.eye.u(origin[0]-r.eye.x,origin[1]-r.eye.y),v=r.eye.v(origin[0]-r.eye.x,origin[1]-r.eye.y);
        if(v<.25f||v>3.5f||Math.abs(u)>1.5f)return null;
        float targetU=u+(1-u)*(v-targetV)/v;
        if(targetU<.75f||targetU>2.3f)return null;
        return r.point(targetU,targetV);
    }
    private static void horizontal(List<Segment> lines,VisagismMapping.Plane p,Kind kind,float from,float to,float[] a,float[] b){
        float v=(p.vertical(a)+p.vertical(b))*.5f;
        add(lines,LEVELS,kind,p.point(from,v),p.point(to,v));
    }
    static Result compute(VisagismMapping.Landmarks lm,NaturalBrowContour[] curves,int tailMode){
        if(lm==null||curves==null||curves.length!=2||curves[0]==null||curves[1]==null)return null;
        VisagismMapping.Side[] refs={VisagismMapping.side(lm,0),VisagismMapping.side(lm,1)};
        VisagismMapping.Plane p=VisagismMapping.plane(lm,refs[0],refs[1]);
        Result result=compute(p,refs,curves,lm.get(10),lm.get(0),tailMode);
        if(result!=null){
            float top=p.vertical(result.segments.get(0).a);
            for(int i=0;i<2;i++){
                float[] q=StartMapping.bridge(lm,i,p,refs[i]);
                if(q!=null)add(result.segments,AXES,Kind.BRIDGE,q,p.point(p.horizontal(q),top));
            }
        }
        return result;
    }
    /** Same construction used by the renderer and the proposal evaluator. */
    static Result compute(VisagismMapping.Plane p,VisagismMapping.Side[] refs,NaturalBrowContour[] curves,
                          float[] forehead,float[] lip,int tailMode){
        if(p==null||refs==null||refs.length!=2||refs[0]==null||refs[1]==null
            ||curves==null||curves.length!=2||curves[0]==null||curves[1]==null)return null;
        Points[] a={new Points(refs[0],curves[0],p),new Points(refs[1],curves[1],p)};
        List<Segment> lines=new ArrayList<>(100);
        float top=Math.min(p.vertical(a[0].au),p.vertical(a[1].au))-p.span*.08f;
        if(VisagismMapping.valid(forehead))top=Math.min(top,p.vertical(forehead));
        float bottom=VisagismMapping.valid(lip)?p.vertical(lip):
                Math.max(p.vertical(refs[0].point(refs[0].alaU,refs[0].alaV)),p.vertical(refs[1].point(refs[1].alaU,refs[1].alaV)));
        add(lines,AXES,Kind.CENTRAL,p.point(0,top),p.point(0,bottom));

        float from=Math.min(p.horizontal(a[0].tip),p.horizontal(a[1].tip));
        float to=Math.max(p.horizontal(a[0].tip),p.horizontal(a[1].tip));
        horizontal(lines,p,Kind.LOWER_LEVEL,from,to,a[0].hl,a[1].hl);
        horizontal(lines,p,Kind.UPPER_LEVEL,from,to,a[0].hu,a[1].hu);
        horizontal(lines,p,Kind.ARCH_LEVEL,from,to,a[0].au,a[1].au);

        add(lines,CROSSES,Kind.SHORT_X,a[0].hl,a[1].hu);
        add(lines,CROSSES,Kind.SHORT_X,a[1].hl,a[0].hu);
        float[] xShort=intersect(a[0].hl,a[1].hu,a[1].hl,a[0].hu);
        add(lines,CROSSES,Kind.LONG_X,a[0].hl,a[1].au);
        add(lines,CROSSES,Kind.LONG_X,a[1].hl,a[0].au);
        float[] xLong=intersect(a[0].hl,a[1].au,a[1].hl,a[0].au);

        for(int i=0;i<2;i++){
            VisagismMapping.Side r=refs[i];NaturalBrowContour c=curves[i];Points q=a[i];
            float[] alar=r.point(r.alaU,r.alaV),outer=r.point(1,0),inner=r.point(0,0);
            add(lines,AXES,Kind.START,alar,p.point(p.horizontal(alar),top));
            add(lines,AXES,Kind.START,inner,p.point(p.horizontal(inner),p.vertical(q.hu)-p.span*.05f));
            add(lines,AXES,Kind.OUTER,outer,p.point(p.horizontal(outer),top));
            if(r.irisUsable){
                float[] iris=r.point(r.limbus,r.limbusV);
                add(lines,AXES,Kind.LIMBUS,iris,p.point(p.horizontal(iris),p.vertical(q.au)-p.span*.06f));
            }
            if(tailMode!=CUPID)add(lines,AXES,Kind.NASAL_TAIL,alar,tailFrom(r,alar,c.center[4]));
            if(tailMode!=NASAL)add(lines,AXES,Kind.CUPID_TAIL,lip,tailFrom(r,lip,c.center[4]));

            for(float f:new float[]{GOLDEN,TWO_THIRDS}){
                float u=c.headLimit+(c.u[4]-c.headLimit)*f;
                float[] up=at(r,c,u,true),down=at(r,c,u,false);
                float h=p.horizontal(mid(up,down));
                add(lines,LEVELS,f==GOLDEN?Kind.GOLDEN:Kind.TWO_THIRDS,
                        p.point(h,p.vertical(up)-p.span*.035f),p.point(h,p.vertical(down)+p.span*.035f));
            }
            add(lines,CROSSES,Kind.EDGE,q.hu,q.au);add(lines,CROSSES,Kind.EDGE,q.au,q.tu);
            add(lines,CROSSES,Kind.EDGE,q.hl,q.al);add(lines,CROSSES,Kind.EDGE,q.al,q.tl);
            add(lines,CROSSES,Kind.EDGE,q.tu,q.tip);add(lines,CROSSES,Kind.EDGE,q.tl,q.tip);
            add(lines,CROSSES,Kind.TAIL_LEVEL,q.hl,p.point(p.horizontal(q.tip),p.vertical(q.hl)));
            for(float f:new float[]{1f/3,2f/3}){
                float u=q.headU+(q.archU-q.headU)*f;
                add(lines,CROSSES,Kind.TRANSITION,at(r,c,u,true),at(r,c,u,false));
            }
            float[] last=null;
            for(int j=0;j<=28;j++){
                float u=c.u[0]+(c.u[4]-c.u[0])*j/28f;
                float[] cur=mid(at(r,c,u,true),at(r,c,u,false));
                if(last!=null)add(lines,INNER,Kind.SPINE,last,cur);last=cur;
            }
        }
        return new Result(p,refs,curves,a,lines,xShort,xLong);
    }
}
