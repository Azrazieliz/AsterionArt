package com.asterion.astra.knowledge;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.*;
import java.io.*;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.asterion.runtime.NativePackage;
import org.asterion.runtime.PackageView;
import org.json.JSONArray;
import org.json.JSONObject;

/** Astra supplies a file grant and specialist navigation. Computational semantics live in the shared runtime. */
public final class KnowledgeReaderActivity extends Activity {
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final List<String> path=new ArrayList<>(); // accessed on the file worker
    private LinearLayout panel;
    private ScrollView scroll;
    private PackageView view;
    private File staged;
    private NativePackage file;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        scroll=new ScrollView(this);
        panel=new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        int p=(int)(20*getResources().getDisplayMetrics().density);
        panel.setPadding(p,p,p,p);
        scroll.addView(panel);setContentView(scroll);home();
    }
    private void label(String text) {
        TextView v=new TextView(this);v.setText(text);v.setTextIsSelectable(true);panel.addView(v);
    }
    private void action(String text,Runnable run) {
        Button b=new Button(this);b.setAllCaps(false);b.setText(text);b.setOnClickListener(v->run.run());panel.addView(b);
    }
    private void home() {
        panel.removeAllViews();setTitle("Computational knowledge");
        action("Open Asterion package",()->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),1));
    }
    private interface Operation {void run() throws Exception;}
    private void work(Operation operation) {
        io.execute(()->{try {operation.run();}catch(Exception e){runOnUiThread(()->{
            if(!isDestroyed()){home();label(String.valueOf(e.getMessage()));}
        });}});
    }
    private void render(Runnable run){runOnUiThread(()->{if(!isFinishing()&&!isDestroyed())run.run();});}
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request!=1||result!=RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();panel.removeAllViews();label("Opening package…");
        work(()->{
            closeFile();staged=File.createTempFile("asterion-",".pkg",getCacheDir());
            try {
                try(InputStream in=getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(staged)){
                    if(in==null)throw new IOException("Document unavailable");
                    byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
                }
                file=new NativePackage(staged);showManifest();
            } catch(Exception e){closeFile();throw e;}
        });
    }
    private JSONObject query(JSONObject request) throws Exception {return new JSONObject(file.request(request.toString()));}
    private static JSONObject method(String name) throws Exception{return new JSONObject().put("method",name);}
    private JSONObject inspect() throws Exception{return query(method("inspect"));}
    private void enter(String child) throws Exception {query(method("embedded").put("id",child));path.add(child);showManifest();}
    private void parent() throws Exception{
        if(!path.isEmpty())path.remove(path.size()-1);
        query(method("root"));
        for(String child:path)query(method("embedded").put("id",child));
        showManifest();
    }
    private void showManifest() throws Exception{
        JSONObject state=inspect(),m=state.getJSONObject("manifest");
        String name=m.getString("id"),profile=m.getString("profile"),rev=state.getString("revision");
        JSONObject objects=m.getJSONObject("objects"),embedded=m.getJSONObject("embedded");
        JSONObject metadata=m.optJSONObject("metadata");boolean nested=!path.isEmpty();
        render(()->{
            home();setTitle(name);label(profile+" · "+rev);
            if(metadata!=null&&metadata.length()>0)label(metadata.toString());
            action("Explore representation",this::showView);
            for(Iterator<String> it=objects.keys();it.hasNext();){String id=it.next();action(id,()->work(()->showObject(id)));}
            for(Iterator<String> it=embedded.keys();it.hasNext();){String id=it.next();action("Open "+id,()->work(()->enter(id)));}
            if(nested)action("Parent package",()->work(this::parent));
        });
    }
    private void showView(){
        LinearLayout layout=new LinearLayout(this);layout.setOrientation(LinearLayout.VERTICAL);
        Button back=new Button(this);back.setText("Package objects");back.setOnClickListener(v->leaveView());layout.addView(back);
        view=new PackageView(this,file);layout.addView(view,new LinearLayout.LayoutParams(-1,0,1));setContentView(layout);
    }
    private void leaveView(){if(view!=null){view.close();view=null;}setContentView(scroll);work(this::showManifest);}
    private void showObject(String id) throws Exception{
        JSONObject o=query(method("object").put("id",id)),m=inspect().getJSONObject("manifest");
        String address=m.getString("id")+"/"+id,structured=o.toString(2);JSONArray entries=m.getJSONArray("entrypoints");
        boolean entry=false;for(int i=0;i<entries.length();i++)entry|=id.equals(entries.getString(i));
        boolean canRun=entry&&"core:operator".equals(o.getString("type"));JSONObject defaults=new JSONObject();
        if(canRun){JSONObject signature=o.getJSONObject("value").getJSONObject("inputs");for(Iterator<String> keys=signature.keys();keys.hasNext();){
            String key=keys.next(),type=signature.getString(key);Object value=JSONObject.NULL;
            switch(type){case "int":value=0;break;case "bool":value=false;break;case "string":value="";break;
                case "record":value=new JSONObject();break;case "list":value=new JSONArray();break;}
            defaults.put(key,value);}}
        render(()->{
            panel.removeAllViews();setTitle(id);action("Package objects",()->work(this::showManifest));
            if(canRun){
                EditText params=new EditText(this);params.setContentDescription("Named inputs as JSON");
                params.setText(defaults.toString());panel.addView(params);
                TextView output=new TextView(this);output.setTextIsSelectable(true);
                action("Execute operator",()->{String raw=params.getText().toString();work(()->{
                    try{String receipt=query(method("run").put("entry",address).put("inputs",new JSONObject(raw))).toString(2);
                        render(()->output.setText(receipt));}catch(Exception e){render(()->output.setText(String.valueOf(e.getMessage())));}
                });});panel.addView(output);
            }label(structured);
        });
    }
    @Override public void onBackPressed(){if(view!=null)leaveView();else super.onBackPressed();}
    private void closeFile(){if(file!=null){file.close();file=null;}if(staged!=null){staged.delete();staged=null;}path.clear();}
    @Override protected void onDestroy(){if(view!=null)view.close();io.execute(this::closeFile);io.shutdown();super.onDestroy();}
}
