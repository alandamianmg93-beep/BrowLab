package com.browlab.app;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;

/** Local, opt-in design snapshots in normalized eye coordinates. History
 * is a visual reference only; never silently install on another face. */
final class SavedBrow {
    final int start,tail,style;
    final String spacing;
    final long time;
    final float[][] points;
    final boolean measured;
    SavedBrow(VisagismDesign.Plan p){
        style=p.style;
        spacing=p.context.mapping.manual==null?"":p.context.mapping.manualLabel();
        start=p.context.mapping.mode;tail=p.context.tailMode;time=System.currentTimeMillis();
        measured=p.contrastSupported;points=new float[2][];
        for(int i=0;i<2;i++)points[i]=sample(p.curve(i));
    }
    private static float[] sample(NaturalBrowContour c){
        float[] result=new float[9*12*2];int pos=0;
        for(int i=0;i<9;i++){
            float[] q=i==8?c.headCap():c.segment(i<4?i:7-i,i<4);
            for(int j=0;j<12;j++){
                float t=i>=4&&i<8?1-j/12f:j/12f,z=1-t;
                for(int k=0;k<2;k++)result[pos++]=z*z*z*q[k]+3*z*z*t*q[k+2]+3*z*t*t*q[k+4]+t*t*t*q[k+6];
            }
        }
        return result;
    }
    private SavedBrow(JSONObject o)throws Exception{
        style=o.optInt("style",0);
        if(!BrowStyle.valid(style))throw new IllegalArgumentException();
        spacing=o.optString("spacing","");
        start=o.getInt("s");tail=o.getInt("t");time=o.getLong("date");measured=o.getBoolean("m");
        if(start<0||start>4||tail<0||tail>2)throw new IllegalArgumentException();
        points=new float[2][216];
        for(int i=0;i<2;i++){
            JSONArray a=o.getJSONArray("p"+i);
            for(int j=0;j<216;j++){
                float x=(float)a.getDouble(j);
                if(!Float.isFinite(x)||Math.abs(x)>3)throw new IllegalArgumentException();
                points[i][j]=x;
            }
        }
    }
    String label(){return android.text.format.DateFormat.format("dd/MM/yyyy HH:mm",time)+" · "+BrowStyle.NAMES[style]+" · "+(spacing.isEmpty()?StartMapping.NAMES[start]:spacing)+(measured?"":" · simulación");}
    private JSONObject json()throws Exception{
        JSONObject o=new JSONObject().put("style",style).put("spacing",spacing).put("date",time).put("m",measured).put("s",start).put("t",tail);
        for(int i=0;i<2;i++){
            JSONArray a=new JSONArray();
            for(float f:points[i])a.put((double)f);
            o.put("p"+i,a);
        }
        return o;
    }
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("browlab_designs_1",Context.MODE_PRIVATE);}
    static List<SavedBrow> read(Context c)throws Exception{
        String data=prefs(c).getString("curves",null);
        List<SavedBrow> list=new ArrayList<>();
        if(data!=null){
            JSONArray a=new JSONArray(ProfileCrypto.decrypt(data,ProfileKeyStore.getOrCreateKey()));
            for(int i=0;i<a.length();i++)list.add(new SavedBrow(a.getJSONObject(i)));
        }
        return list;
    }
    static void write(Context c,List<SavedBrow> list)throws Exception{
        JSONArray a=new JSONArray();for(SavedBrow b:list)a.put(b.json());
        SharedPreferences.Editor edit=prefs(c).edit();
        if(list.isEmpty())edit.remove("curves");
        else edit.putString("curves",ProfileCrypto.encrypt(a.toString(),ProfileKeyStore.getOrCreateKey()));
        if(!edit.commit())throw new java.io.IOException();
    }
}
