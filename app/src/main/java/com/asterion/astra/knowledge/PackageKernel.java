package com.asterion.astra.knowledge;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Offline integer IR in Astra. Read authority is derived from each calling snapshot. */
final class PackageKernel {
    interface Source {
        JSONObject manifest(String revision) throws Exception;
        JSONObject object(String revision,String id) throws Exception;
    }
    private final Source source;
    private int steps;
    private long valueBudget = 8L << 20;
    private long random;
    PackageKernel(Source source) { this.source=source; }
    static void check(boolean ok,String message) {
        if(!ok) throw new IllegalArgumentException(message);
    }
    private void charge(int depth) {
        check(++steps<=10000 && depth<=96,"E_LIMIT · execution budget");
    }
    private Object count(Object o) {
        valueBudget-=String.valueOf(o).length();
        check(valueBudget>=0,"E_LIMIT · value budget");
        return o;
    }
    static long integer(Object x) {
        check(x instanceof Integer || x instanceof Long,"E_TYPE · integer required");
        long n=((Number)x).longValue();
        check(n>=-9007199254740991L && n<=9007199254740991L,"E_TYPE · integer overflow");
        return n;
    }
    private static boolean bool(Object x) {check(x instanceof Boolean,"E_TYPE · Boolean required");return (Boolean)x;}
    private static boolean matches(Object x,String t) {
        switch(t) {
            case "int": integer(x);return true;
            case "bool": return x instanceof Boolean;
            case "string": return x instanceof String;
            case "record": return x instanceof JSONObject;
            case "list": return x instanceof JSONArray;
            case "json": return x!=null;
            default:return false;
        }
    }
    static List<String> keys(JSONObject o) {
        List<String> ks=new ArrayList<>();o.keys().forEachRemaining(ks::add);Collections.sort(ks);return ks;
    }
    static String locate(Source s,String rev,String target) throws Exception {
        String[] parts=target.split("/",-1);check(parts.length==2,"E_DEFINITION · invalid address");
        JSONObject m=s.manifest(rev);
        if(m.getString("id").equals(parts[0])) return rev;
        JSONObject deps=m.getJSONObject("dependencies");
        check(deps.has(parts[0]),"E_SCOPE · undeclared dependency");
        String pinned=deps.getString(parts[0]);
        check(s.manifest(pinned).getString("id").equals(parts[0]),"E_INTEGRITY · dependency mismatch");
        return pinned;
    }
    JSONObject run(String revision,String id,JSONObject inputs) throws Exception {
        JSONObject m=source.manifest(revision);JSONArray entries=m.getJSONArray("entrypoints");boolean allowed=false;
        for(int i=0;i<entries.length();i++) allowed|=id.equals(entries.getString(i));
        check(allowed,"E_SCOPE · private operator");
        Object result=invoke(revision,source.object(revision,id),inputs,0);
        return new JSONObject().put("entrypoint",m.getString("id")+"/"+id).put("revision",revision)
                .put("seed",0).put("inputs",inputs).put("result",result).put("steps",steps);
    }
    private Object invoke(String rev,JSONObject obj,JSONObject params,int depth) throws Exception {
        charge(depth);
        check(obj.getString("type").equals("core:operator"),"E_COMPONENT · unsupported native component");
        JSONArray refs=obj.getJSONArray("refs");
        for(int i=0;i<refs.length();i++) {
            JSONObject ref=refs.getJSONObject(i);String addr=ref.getString("target");
            JSONObject actual=source.object(locate(source,rev,addr),addr.split("/")[1]);
            check(ref.getString("type").equals(actual.getString("type")),"E_TYPE · relationship mismatch");
        }
        JSONObject v=obj.getJSONObject("value"), types=v.getJSONObject("inputs");
        check(keys(params).equals(keys(types)),"E_TYPE · input names");
        for(String k:keys(types))check(matches(params.get(k),types.getString(k)),"E_TYPE · "+k);
        assertions(v.optJSONArray("requires"),rev,params,depth);
        Object result=eval(v.getJSONObject("body"),rev,params,depth+1);
        check(matches(result,v.getString("output")),"E_TYPE · output type");
        JSONObject post=copy(params);post.put("result",result); assertions(v.optJSONArray("ensures"),rev,post,depth);
        return count(result);
    }
    private static JSONObject copy(JSONObject o) throws Exception {
        JSONObject c=new JSONObject();for(String k:keys(o))c.put(k,o.get(k));return c;
    }
    private void assertions(JSONArray items,String rev,JSONObject scope,int d) throws Exception {
        if(items==null)return;
        for(int i=0;i<items.length();i++)check(bool(eval(items.getJSONObject(i),rev,scope,d+1)),"E_CONSTRAINT · assertion failed");
    }
    private static Object field(Object value,Object key) throws Exception {
        if(value instanceof JSONObject && key instanceof String)return ((JSONObject)value).get((String)key);
        if(value instanceof JSONArray){long i=integer(key);check(i>=0 && i<((JSONArray)value).length(),"E_DEFINITION · index");return ((JSONArray)value).get((int)i);}
        throw new IllegalArgumentException("E_TYPE · invalid path");
    }
    private static boolean equal(Object a,Object b) throws Exception {
        if(a instanceof JSONObject && b instanceof JSONObject) {
            JSONObject x=(JSONObject)a,y=(JSONObject)b;if(!keys(x).equals(keys(y)))return false;
            for(String k:keys(x))if(!equal(x.get(k),y.get(k)))return false;return true;
        }
        if(a instanceof JSONArray && b instanceof JSONArray){
            JSONArray x=(JSONArray)a,y=(JSONArray)b;if(x.length()!=y.length())return false;
            for(int i=0;i<x.length();i++)if(!equal(x.get(i),y.get(i)))return false;return true;
        }
        if(a instanceof Number && b instanceof Number)return integer(a)==integer(b);
        return a.equals(b);
    }
    private Object eval(JSONObject e,String rev,JSONObject scope,int depth) throws Exception {
        charge(depth);String op=e.getString("op");JSONArray args=e.optJSONArray("args");
        switch(op) {
            case "lit":return count(e.get("value"));
            case "input":return count(scope.get(e.getString("name")));
            case "gap":throw new IllegalArgumentException("E_SEMANTIC · "+e.getString("reason"));
            case "random32":random=(1664525L*random+1013904223L)&0xffffffffL;return random;
            case "if":return eval(e.getJSONObject(bool(eval(e.getJSONObject("cond"),rev,scope,depth+1))?"then":"else"),rev,scope,depth+1);
            case "read":case "field":{
                Object value;
                if(op.equals("read")){
                    String target=e.getString("target");JSONObject o=source.object(locate(source,rev,target),target.split("/")[1]);
                    if(o.getString("type").equals("core:gap"))throw new IllegalArgumentException("E_SEMANTIC · "+o.getJSONObject("value").getString("reason"));
                    value=o.get("value");
                }else value=eval(e.getJSONObject("value"),rev,scope,depth+1);
                JSONArray path=e.getJSONArray("path");for(int i=0;i<path.length();i++)value=field(value,path.get(i));return count(value);
            }
            case "call":case "record":{
                JSONObject items=e.getJSONObject(op.equals("call")?"inputs":"items"),result=new JSONObject();
                for(String k:keys(items))result.put(k,eval(items.getJSONObject(k),rev,scope,depth+1));
                if(op.equals("record"))return count(result);
                String target=e.getString("target"),owner=locate(source,rev,target);
                return invoke(owner,source.object(owner,target.split("/")[1]),result,depth+1);
            }
            case "array":case "filter":case "map":{
                boolean literal=op.equals("array");
                JSONArray in=literal?e.getJSONArray("items"):(JSONArray)eval(e.getJSONObject("source"),rev,scope,depth+1);
                JSONArray out=new JSONArray();
                for(int i=0;i<in.length();i++){
                    if(literal)out.put(eval(in.getJSONObject(i),rev,scope,depth+1));
                    else {
                        JSONObject local=copy(scope);local.put(e.getString("name"),in.get(i));
                        Object value=eval(e.getJSONObject("body"),rev,local,depth+1);
                        if(op.equals("map"))out.put(value);else if(bool(value))out.put(in.get(i));
                    }
                }
                return count(out);
            }
            default:break;
        }
        check(args!=null && args.length()==((op.equals("not")||op.equals("length"))?1:2),"E_OPERATOR · operand count");
        Object a=eval(args.getJSONObject(0),rev,scope,depth+1);
        if(op.equals("not"))return !bool(a);
        if(op.equals("length")){
            if(a instanceof JSONArray)return ((JSONArray)a).length();
            if(a instanceof JSONObject)return ((JSONObject)a).length();
            check(a instanceof String,"E_TYPE · expected collection");String s=(String)a;return s.codePointCount(0,s.length());
        }
        if(op.equals("and")&&!bool(a))return false;
        if(op.equals("or")&&bool(a))return true;
        Object b=eval(args.getJSONObject(1),rev,scope,depth+1);
        if(op.equals("and")||op.equals("or"))return bool(b);
        if(op.equals("eq"))return equal(a,b);
        long x=integer(a),y=integer(b);
        switch(op){
            case "lt":return x<y;
            case "add":return integer(Math.addExact(x,y));
            case "sub":return integer(Math.subtractExact(x,y));
            case "mul":return integer(Math.multiplyExact(x,y));
            case "mod":check(y>0,"E_CONSTRAINT · positive modulus required");return Math.floorMod(x,y);
            default:throw new IllegalArgumentException("E_OPERATOR · "+op);
        }
    }
}
