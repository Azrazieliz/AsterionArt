package com.asterion.astra.knowledge;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Bundle;
import android.widget.*;
import org.json.JSONObject;
import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.*;
import java.util.zip.InflaterInputStream;

/** Private, offline inspector inside Astra. Only the user's selected document is staged. */
public final class KnowledgeReaderActivity extends Activity {
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private LinearLayout panel;
    private File staged;
    private SQLiteDatabase db;
    private String root;
    private final Deque<String> history = new ArrayDeque<>();

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll = new ScrollView(this);
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        int padding = (int)(20 * getResources().getDisplayMetrics().density);
        panel.setPadding(padding,padding,padding,padding);
        scroll.addView(panel);
        setContentView(scroll);
        home();
    }
    private void label(String text) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextIsSelectable(true);
        panel.addView(v);
    }
    private void action(String text, Runnable onClick) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(text);
        b.setOnClickListener(v -> onClick.run());
        panel.addView(b);
    }
    private void home() {
        panel.removeAllViews();
        setTitle("Computational knowledge");
        action("Open Asterion package", () -> startActivityForResult(
            new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE), 1));
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request,result,data);
        if (request!=1 || result!=RESULT_OK || data==null || data.getData()==null) return;
        panel.removeAllViews();
        label("Opening package…");
        io.submit(() -> {
            try {
                closeFile();
                staged=File.createTempFile("asterion-", ".db",getCacheDir());
                try (InputStream input=getContentResolver().openInputStream(data.getData());
                     OutputStream out=new FileOutputStream(staged)) {
                    if(input==null) throw new IOException("Document unavailable");
                    byte[] buf=new byte[65536];
                    int n;
                    while ((n=input.read(buf))!=-1) {
                        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                        out.write(buf,0,n);
                    }
                }
                db=SQLiteDatabase.openDatabase(staged.getPath(),null,
                        SQLiteDatabase.OPEN_READONLY|SQLiteDatabase.NO_LOCALIZED_COLLATORS);
                db.execSQL("PRAGMA trusted_schema=OFF");
                if (!"1095980114".equals(scalar("PRAGMA application_id")) ||
                        !"2".equals(scalar("PRAGMA user_version"))) throw new IOException("Unsupported package version");
                validateTables();
                root=scalar("SELECT hash FROM heads WHERE name='main'");
                showManifest(root);
            } catch (Exception e) { closeFile(); error(e); }
        });
    }
    private void validateTables() throws IOException {
        String[] defs={
            "CREATE TABLE blocks(hash TEXT PRIMARY KEY, codec TEXT NOT NULL, size INTEGER NOT NULL, payload BLOB NOT NULL) WITHOUT ROWID",
            "CREATE TABLE heads(name TEXT PRIMARY KEY, hash TEXT NOT NULL) WITHOUT ROWID",
            "CREATE TABLE snapshots(hash TEXT PRIMARY KEY, manifest BLOB NOT NULL) WITHOUT ROWID"};
        try(Cursor c=db.rawQuery("SELECT sql FROM sqlite_master ORDER BY name",null)) {
            for(String def:defs) if(!c.moveToNext() || !def.equals(c.getString(0))) throw new IOException("Invalid package schema");
            if(c.moveToNext()) throw new IOException("Unsupported schema extension");
        }
    }
    private String scalar(String sql,String...args) throws IOException {
        try(Cursor c=db.rawQuery(sql,args)) {
            if(!c.moveToFirst()) throw new IOException("Entry unavailable");
            return c.getString(0);
        }
    }
    private static JSONObject checked(byte[] raw,String hash) throws Exception {
        byte[] actual=MessageDigest.getInstance("SHA-256").digest(raw);
        StringBuilder hex=new StringBuilder(64);
        for(byte b:actual) hex.append(String.format(Locale.ROOT,"%02x",b&255));
        if(!hex.toString().equals(hash)) throw new IOException("Content digest mismatch");
        return new JSONObject(new String(raw,StandardCharsets.US_ASCII));
    }
    private JSONObject manifest(String rev) throws Exception {
        try(Cursor c=db.rawQuery("SELECT manifest FROM snapshots WHERE hash=? AND length(manifest)<=1048576",new String[]{rev})) {
            if(!c.moveToFirst()) throw new IOException("Manifest unavailable or exceeds this reader's 1 MiB inspection budget");
            return checked(c.getBlob(0),rev);
        }
    }
    private void showManifest(String rev) throws Exception {
        JSONObject m=manifest(rev);
        String name=m.getString("id"), profile=m.getString("profile");
        JSONObject objects=m.getJSONObject("objects"), embedded=m.getJSONObject("embedded");
        runOnUiThread(() -> {
            if(isDestroyed()) return;
            home(); setTitle(name);
            label(profile+" · "+rev);
            JSONObject meta=m.optJSONObject("metadata");
            if(meta!=null && meta.length()>0) label(meta.toString());
            for(Iterator<String> it=objects.keys();it.hasNext();) {
                String id=it.next();
                action(id,()->io.submit(()->{try {showObject(rev,id,objects.getString(id));} catch(Exception e){error(e);}}));
            }
            for(Iterator<String> it=embedded.keys();it.hasNext();) {
                String id=it.next();
                action("Open "+id,()->{history.push(rev);navigate(embedded.optString(id));});
            }
            if(!history.isEmpty()) action("Parent package",()->navigate(history.pop()));
        });
    }
    private void navigate(String rev) {
        io.submit(()->{try {showManifest(rev);} catch(Exception e){error(e);}});
    }
    private void showObject(String rev,String id,String key) throws Exception {
        try(Cursor c=db.rawQuery("SELECT codec,size,payload FROM blocks WHERE hash=? AND size BETWEEN 0 AND 1048576 AND length(payload)<=1048576",new String[]{key})) {
            if(!c.moveToFirst()) throw new IOException("Object unavailable or exceeds this reader's inspection budget");
            byte[] raw=c.getBlob(2);
            int size=c.getInt(1);
            if("zlib".equals(c.getString(0))) {
                try(InputStream in=new InflaterInputStream(new ByteArrayInputStream(raw))) {
                    byte[] decoded=new byte[size];
                    new DataInputStream(in).readFully(decoded);
                    if(in.read()!=-1) throw new IOException("Compressed extent mismatch");
                    raw=decoded;
                }
            } else if(!"raw".equals(c.getString(0))) throw new IOException("Unsupported codec");
            if(raw.length!=size) throw new IOException("Object size mismatch");
            JSONObject obj=checked(raw,key);
            if(!id.equals(obj.getString("id"))) throw new IOException("Object identity mismatch");
            String view=obj.toString(2);
            runOnUiThread(()->{
                if(isDestroyed()) return;
                panel.removeAllViews(); setTitle(id); action("Package objects",()->navigate(rev));label(view);
            });
        }
    }
    private void error(Exception e) {
        runOnUiThread(()->{if(!isDestroyed()){home();label(e.getMessage()==null?"Package unavailable":e.getMessage());}});
    }
    private void closeFile() {
        if(db!=null){db.close();db=null;}
        if(staged!=null){staged.delete();staged=null;}
        runOnUiThread(history::clear);
    }
    @Override protected void onDestroy() {
        io.submit(this::closeFile); io.shutdown();
        super.onDestroy();
    }
}
