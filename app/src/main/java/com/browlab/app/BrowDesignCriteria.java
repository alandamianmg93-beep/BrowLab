package com.browlab.app;

import java.util.Arrays;
import java.util.Locale;

/** Evaluation of the 15 mapping references, operating on the exact construction
 * generated from each candidate. Distances are projected/normalized, not
 * calibrated physical measurements. No score measures beauty or hair coverage. */
final class BrowDesignCriteria {
    static final int COUNT=15, DYNAMIC=7, SHAPE=14;
    static final String[] NAMES={
        "Eje central","Nacimiento y verticales nasales","Límite lateral del arco",
        "Diagonal de cola","Base inferior","Grosor y nivel superior",
        "Altura máxima de arcos","Ojos abiertos/cerrados","Proporción del arco",
        "Cruce corto","Cruce largo","Seis puntos y nivel de cola",
        "Transiciones del cuerpo","Espina geométrica","Continuidad del perímetro"
    };
    // Soft engineering weights. The dynamic check and the hard validation
    // are not treated as desired anatomical distances.
    private static final float[] WEIGHT={.22f,.22f,.18f,.16f,.28f,.26f,.64f,0,
        .15f,.16f,.28f,.24f,.24f,.16f,.10f};
    static final float EPS=.00001f;
    private BrowDesignCriteria(){}

    static final class Context {
        final BrowConstruction.Result baseline;
        final boolean[] arch=new boolean[2];
        final int[] tailReference=new int[2];
        final float[] lip;
        final float bilateralWeight,dynamic;
        final int tailMode;
        final float desiredLift[];
        StartMapping mapping;
        final NaturalBrowContour[] finalCurves=new NaturalBrowContour[2];
        Context(BrowConstruction.Result r,float[] lip,int tailMode,float dynamic){
            baseline=r;this.lip=VisagismMapping.valid(lip)?lip.clone():null;this.tailMode=tailMode;
            this.dynamic=Float.isFinite(dynamic)&&dynamic>=0?dynamic:Float.NaN;
            // The comparison describes variability, not muscle/bone identity.
            // Without a comparison, soften bilateral symmetry rather than
            // making an unverified correction. Even with it, never make it rigid.
            bilateralWeight=Float.isFinite(this.dynamic)?Math.max(.25f,.85f-8*this.dynamic):.55f;
            desiredLift=new float[2];
            for(int i=0;i<2;i++){
                float lift=VisagismMapping.lift(r.curve[i],r.side[i],r.plane);
                arch[i]=lift>.035f;
                float flatten=Float.isFinite(r.plane.aspect)?Math.max(0,Math.min(.15f,(r.plane.aspect-1.35f)*.35f)):0;
                desiredLift[i]=lift*(1-flatten);
                tailReference[i]=resolveTail(r,i,this.lip,tailMode);
            }
        }
    }
    static final class Assessment {
        final float[] deviation;
        final boolean valid;
        Assessment(float[] d,boolean valid){deviation=d;this.valid=valid;}
        int measured(){
            int n=0;for(float x:deviation)if(Float.isFinite(x))n++;return n;
        }
    }
    static Context context(BrowConstruction.Result base,float[] lip,int mode,float dynamic){
        if(base==null||mode<BrowConstruction.NASAL||mode>BrowConstruction.BOTH)return null;
        return new Context(base,lip,mode,dynamic);
    }
    private static float sq(float x){return x*x;}
    private static float mean(float sum,int n){return n==0?Float.NaN:sum/n;}
    private static float dist(float[] a,float[] b,float scale){return BrowTrackingPose.distance(a,b)/scale;}
    private static float symmetry(VisagismMapping.Plane p,float[] a,float[] b){
        return Math.abs(p.horizontal(a)+p.horizontal(b))/p.span;
    }
    private static boolean bilateral(int i){return i==0||i==4||i==5||i==6||i==9||i==10;}
    private static float weight(Context c,int i){return WEIGHT[i]*(bilateral(i)?c.bilateralWeight:1);}
    private static float cross(BrowConstruction.Result r,float[] q){
        return q==null?Float.NaN:Math.abs(r.plane.horizontal(q))/r.plane.span;
    }
    private static float tailDistance(BrowConstruction.Result r,int i,float[] lip,int ref){
        VisagismMapping.Side s=r.side[i];
        float[] origin=ref==BrowConstruction.CUPID?lip:s.point(s.alaU,s.alaV);
        float[] t=BrowConstruction.tailFrom(s,origin,r.curve[i].center[4]);
        return t==null?Float.NaN:dist(t,r.points[i].tip,s.eye.length);
    }
    private static int resolveTail(BrowConstruction.Result r,int i,float[] lip,int mode){
        float a=tailDistance(r,i,lip,BrowConstruction.NASAL),b=tailDistance(r,i,lip,BrowConstruction.CUPID);
        if(mode==BrowConstruction.NASAL)return Float.isFinite(a)?mode:-1;
        if(mode==BrowConstruction.CUPID)return Float.isFinite(b)?mode:-1;
        if(!Float.isFinite(a)&&!Float.isFinite(b))return -1;
        return !Float.isFinite(a)||(Float.isFinite(b)&&b<a)?BrowConstruction.CUPID:BrowConstruction.NASAL;
    }
    static Assessment evaluate(Context context,BrowConstruction.Result r){
        if(context==null||r==null)return null;
        float[] d=new float[COUNT];Arrays.fill(d,Float.NaN);
        BrowConstruction.Points a=r.points[0],b=r.points[1];
        VisagismMapping.Plane p=r.plane;
        // 1: paired head, apex and tip projected around the same centre axis.
        d[0]=(symmetry(p,BrowConstruction.mid(a.hu,a.hl),BrowConstruction.mid(b.hu,b.hl))
                +symmetry(p,a.au,b.au)+symmetry(p,a.tip,b.tip))/3;
        float start=0,outer=0,tail=0,phi=0,six=0,transition=0,spine=0,smooth=0;
        int outerN=0,tailN=0,phiN=0;
        boolean valid=true;
        for(int i=0;i<2;i++){
            NaturalBrowContour c=r.curve[i],base=context.baseline.curve[i];
            VisagismMapping.Side ref=r.side[i];BrowConstruction.Points q=r.points[i];
            // 2: actual head interval between anatomical nasal and inner-eye verticals.
            start+=context.mapping!=null?Math.abs(c.headLimit-context.mapping.goal[i]):VisagismMapping.intervalDistance(c.headLimit,ref.headMin(p,c.center[0]),ref.headMax(p,c.center[0]));
            // 3: actual upper apex relative to the outer control line; measured
            // limbus is an additional lower bound only when reliable.
            if(context.arch[i]){
                float v=BrowConstruction.edge(c,q.archU,true),limit=ref.verticalAt(p,1,0,v);
                float lo=ref.irisUsable?ref.verticalAt(p,ref.limbus,ref.limbusV,v):Float.NEGATIVE_INFINITY;
                outer+=ref.irisUsable?VisagismMapping.intervalDistance(q.archU,Math.min(lo,limit),Math.max(lo,limit)):
                        Math.max(0,q.archU-limit);
                outerN++;
                // 9: both conventional proportions form a range, never an exact golden ratio.
                phi+=VisagismMapping.intervalDistance(r.archFraction[i],BrowConstruction.GOLDEN,BrowConstruction.TWO_THIRDS);
                phiN++;
            }
            // 4: freeze the choice of alternative relative to the baseline.
            // Do not select another line merely to make a candidate score better.
            if(context.tailReference[i]>=0){
                float t=tailDistance(r,i,context.lip,context.tailReference[i]);
                if(Float.isFinite(t)){tail+=t;tailN++;}else valid=false;
            }
            // 12: six edge anchors should be ordered and taper towards the actual tip.
            float h=dist(q.hu,q.hl,ref.eye.length),arch=dist(q.au,q.al,ref.eye.length),
                    end=dist(q.tu,q.tl,ref.eye.length);
            six+=Math.max(0,r.tailLevel[i]/p.span)+Math.max(0,end-Math.min(h,arch))
                    +Math.abs(VisagismMapping.lift(c,ref,p)-context.desiredLift[i]);
            valid&=q.headU<=q.archU+EPS&&q.archU<=c.u[4]+EPS&&h>0&&end>=0;
            // 13: compare width transversals on the same interval shown in the
            // construction (head -> actual arch). Penalize uneven transitions,
            // rather than enforcing an exact fixed width or artificially filling hair.
            float[] widths=new float[4];
            for(int j=0;j<4;j++){
                float u=q.headU+(q.archU-q.headU)*j/3f;
                widths[j]=BrowConstruction.edge(c,u,false)-BrowConstruction.edge(c,u,true);
            }
            for(int j=1;j<3;j++)transition+=Math.abs(widths[j+1]-2*widths[j]+widths[j-1])*.5f;
            // Encourage a relatively even body, and natural taper. Width is
            // a soft comparison in measured eye units, not a 6/8/9 mm requirement.
            transition+=Math.abs(c.radius[1]-c.radius[2])*.8f+Math.max(0,c.radius[3]-c.radius[2]);
            // 14,15: curvature of spine and both borders, using a shared
            // sampled curve. Upper/lower never cross; no hairs are inferred.
            float[] prev=new float[3],last=new float[3];
            float du=(c.u[4]-c.u[0])/24f;
            if(!Float.isFinite(du)||du<=0){valid=false;continue;}
            for(int j=0;j<=24;j++){
                float u=c.u[0]+du*j,up=BrowConstruction.edge(c,u,true),down=BrowConstruction.edge(c,u,false);
                if(!Float.isFinite(up)||!Float.isFinite(down)||up>down+EPS){valid=false;break;}
                float[] v={(up+down)*.5f,up,down};
                if(j>=2){
                    spine+=Math.abs(v[0]-2*last[0]+prev[0])/du/23;
                    smooth+=(Math.abs(v[1]-2*last[1]+prev[1])+Math.abs(v[2]-2*last[2]+prev[2]))/du/46;
                }
                prev=last;last=v;
            }
            float dh=c.headLimit-base.headLimit,dt=c.u[4]-base.u[4];
            valid&=c.radius[4]==0;
            if(context.mapping==null)valid&=Math.abs(dh)<.001f&&Math.abs(dt)<.001f;
            else valid&=Math.abs(dh)<=Math.abs(context.mapping.delta[i])+EPS&&dh*context.mapping.delta[i]>=-EPS
                &&Math.abs(dt)<=Math.abs(context.mapping.tip[i])+EPS&&dt*context.mapping.tip[i]>=-EPS
                &&Math.abs(p.horizontal(ref.point(c.headLimit,c.center[0])))>(context.mapping.manual==null?.10f:.025f)*p.span;
        }
        d[1]=start/2;d[2]=mean(outer,outerN);d[3]=mean(tail,tailN);
        // 5–7: the same heights reported by the renderer, normalized by
        // interocular centre spacing; central body width difference is added
        // to the upper-level/thickness comparison.
        d[4]=Math.abs(r.headDelta)/p.span;
        d[5]=(Math.abs(r.upperDelta)+Math.abs(r.thicknessA-r.thicknessB))/p.span*.5f
                +Math.abs(VisagismMapping.width(r.curve[0])-VisagismMapping.width(r.curve[1]))*.5f;
        d[6]=Math.abs(r.archDelta)/p.span;
        d[7]=context.dynamic;
        d[8]=mean(phi,phiN);d[9]=cross(r,r.shortCross);d[10]=cross(r,r.longCross);
        d[11]=six/2;d[12]=transition/2;d[13]=spine/2;d[14]=smooth/2;
        return new Assessment(d,valid);
    }
    /** Comparisons share precisely the baseline set of measurable criteria.
     * Missing a formerly measurable criterion is a rejection, never a win. */
    static float score(Context c,Assessment measured,Assessment base){
        if(measured==null||base==null||!measured.valid)return Float.POSITIVE_INFINITY;
        float cost=0;
        for(int i=0;i<COUNT;i++){
            if(i==DYNAMIC||!Float.isFinite(base.deviation[i]))continue;
            if(!Float.isFinite(measured.deviation[i]))return Float.POSITIVE_INFINITY;
            float w=weight(c,i),v=measured.deviation[i],initial=base.deviation[i];
            cost+=w*sq(v);
            // Rejecting all trade-offs can produce no shape change; instead
            // penalize worsening any individual criterion more strongly.
            cost+=2*w*sq(Math.max(0,v-initial));
        }
        return cost;
    }
    static String tailLabel(int x){return x==BrowConstruction.NASAL?"ala nasal":x==BrowConstruction.CUPID?"labio superior":"no evaluable";}
    static String report(Context c,Assessment before,Assessment after,boolean contrastSupported){
        StringBuilder s=new StringBuilder("AUDITORÍA DE LAS 15 REFERENCIAS\n");
        s.append(contrastSupported?"Comparación: bandas observadas → propuesta. ":
                "Comparación: referencia anatómica estimada → simulación geométrica. No se midió el contorno del vello. Solo vista previa. ");
        s.append("Índices normalizados de discrepancia; menores valores indican menos discrepancia geométrica, no mayor belleza.\n");
        for(int i=0;i<COUNT;i++){
            s.append(i+1).append(". ").append(NAMES[i]).append(": ");
            float a=before.deviation[i],b=after.deviation[i];
            if(i==DYNAMIC){
                if(Float.isFinite(c.dynamic))s.append(String.format(Locale.US,"variación bilateral observada %.1f%% del ancho interocular; se modera la simetría.",100*c.dynamic));
                else s.append("no medido; se reduce el peso de simetría. Usa la comparación de ojos con el mismo rostro.");
            }else if(!Float.isFinite(a)||!Float.isFinite(b)){
                s.append("no evaluable / no aplica; no se inventó una referencia.");
            }else{
                String label=Math.abs(a-b)<.0005f?"conservado":b<a?"mejoró":"compromiso";
                s.append(String.format(Locale.US,"%s · %.4f → %.4f",label,a,b));
                if(i==1&&c.mapping!=null)s.append(" · ").append(c.mapping.manualLabel());
                if(i==3)s.append(" · A: ").append(tailLabel(c.tailReference[0])).append("; B: ").append(tailLabel(c.tailReference[1]));
                if(i==5)s.append(" · sin mm calibrados");
                if(i==13)s.append(" · no dirección del pelo");
                if(i==14)s.append(after.valid?" · contorno válido":" · contorno inválido");
            }
            s.append('\n');
        }
        return s.append("El objetivo no obliga a que las 15 discrepancias sean cero. Las modificaciones manuales pueden extenderse fuera del vello observado.").toString();
    }
}
