// Copyright (c) Bingo R.S. | SPDX-License-Identifier: MIT
package kz.rs.cards;

import java.io.*;
import java.util.*;
import java.security.*;
import org.json.*;
import static java.nio.charset.StandardCharsets.UTF_8;

// One exchange over an authenticated, encrypted Bluetooth RFCOMM socket.
// Both sides build the same ordered plan, always described from the host's perspective.
final class Sync {
 static final int MAGIC=0x52534301, LIMIT=64*1024*1024, FRAME=12*1024*1024;
 static final String[] FIELDS={"name","data","format","front","back","logo","note","color","customColor","autoLabel","usedAt"};
 interface Client {
  void verify(String code,boolean coupons)throws Exception;
  void review(Plan plan,boolean host)throws Exception;
  void progress(String message);
  boolean commit(JSONObject next)throws Exception;
 }
 static void check(boolean ok)throws IOException{if(!ok)throw new IOException("Invalid synchronization data");}
 static byte[] hash(byte[] b)throws Exception{return MessageDigest.getInstance("SHA-256").digest(b);}
 static String digest(String s)throws Exception{return android.util.Base64.encodeToString(hash(s.getBytes(UTF_8)),2);}
 static JSONArray array(JSONArray src){
  JSONArray dst=new JSONArray();
  if(src!=null)for(int i=0;i<src.length();i++)dst.put(src.opt(i));
  return dst;
 }
 static String shopKey(String s){return s.trim().toLowerCase(Locale.ROOT);}
 static JSONObject fields(JSONObject item)throws Exception{
  JSONObject out=new JSONObject();
  for(String k:FIELDS)if(item.has(k))out.put(k,item.get(k));
  return out;
 }
 static class Row {
  final JSONObject meta,local;
  String id,key,scope;
  Row(JSONObject m,JSONObject original)throws Exception{
   meta=m;local=original;
   String shop=m.getString("shop");
   scope=shopKey(shop);
   check(shop.isEmpty()||!scope.isEmpty());
   id=scope+"\n"+UUID.fromString(m.getString("id"));
   key=scope+"\n"+m.getString("key");
   check(!m.getString("name").trim().isEmpty()&&m.getString("hash").length()==44);
  }
  static Row from(JSONObject item,String shop)throws Exception{
   String data=item.optString("data"),number=Main.cardNumber(data);
   check(!number.isEmpty()||!item.optString("front").isEmpty());
   String key=number.isEmpty()?"p"+digest(item.getString("front")):"n"+digest(number);
   String tail=number.matches("[0-9]{5,}")?" •"+number.substring(number.length()-4):"";
   JSONObject m=new JSONObject().put("id",item.getString("id")).put("shop",shop)
    .put("name",item.getString("name")).put("key",key).put("tail",tail)
    .put("private",item.optBoolean("private")).put("used",item.has("usedAt"))
    .put("hash",digest(fields(item).toString()))
    .put("pics",digest(digest(item.optString("front"))+digest(item.optString("back"))+digest(item.optString("logo"))))
    .put("note",digest(item.optString("note"))).put("format",item.optString("format"))
    .put("color",item.optInt("color"));
   return new Row(m,item);
  }
  String label(){
   String name=meta.optString("name")+meta.optString("tail");
   return scope.isEmpty()?name:meta.optString("shop")+" · "+name+(meta.optBoolean("used")?" (использован)":" (активен)");
  }
 }
 static class ListData {
  final List<Row> rows=new ArrayList<>();
  final Map<String,Row> ids=new HashMap<>(),keys=new HashMap<>();
  final Set<Row> ambiguous=new HashSet<>();
  void add(Row r){
   rows.add(r);
   for(Row old:new Row[]{ids.put(r.id,r),keys.put(r.key,r)})if(old!=null){ambiguous.add(old);ambiguous.add(r);}
  }
  JSONArray manifest(){JSONArray a=new JSONArray();for(Row r:rows)a.put(r.meta);return a;}
  void read(JSONArray a,String shop,boolean allowPrivate)throws Exception{
   if(a==null)return;
   for(int i=0;i<a.length();i++){
    JSONObject c=a.getJSONObject(i);
    if(allowPrivate||!c.optBoolean("private"))add(Row.from(c,shop));
   }
  }
  static ListData local(JSONObject db,boolean coupons,boolean allowPrivate)throws Exception{
   ListData l=new ListData();
   l.read(db.getJSONArray("cards"),"",allowPrivate);
   JSONArray shops=db.optJSONArray("shops");
   if(coupons&&shops!=null)for(int i=0;i<shops.length();i++){
    JSONObject s=shops.getJSONObject(i);l.read(s.getJSONArray("items"),s.getString("name"),allowPrivate);
   }
   return l;
  }
 }
 static class Change {
  final Row a,b;
  int source; // 0 skip, 1 host, 2 guest
  Change(Row x,Row y){a=x;b=y;source=a==null?2:b==null?1:0;}
  boolean conflict(){return a!=null&&b!=null;}
  String differences(){
   StringJoiner text=new StringJoiner(", ");
   String[] fields={"name","key","format","pics","note","color","used"};
   String[] labels={"название","номер","формат","фото или логотип","заметка","цвет","статус"};
   for(int i=0;i<fields.length;i++)if(!a.meta.optString(fields[i]).equals(b.meta.optString(fields[i])))text.add(labels[i]);
   return text.length()==0?"Разные версии записи":"Отличаются — "+text;
  }
  Row source(){return source==1?a:b;}
 }
 static class Plan {
  final List<Change> changes=new ArrayList<>();
  int skipped;
  Plan(ListData a,ListData b){
   Set<Row> seen=new HashSet<>();
   for(Row r:a.rows){
    Row id=b.ids.get(r.id),key=b.keys.get(r.key),other=id!=null?id:key;
    if(id!=null)seen.add(id);
    if(key!=null)seen.add(key);
    if(a.ambiguous.contains(r)||b.ambiguous.contains(other)||id!=null&&key!=null&&id!=key||
       other!=null&&(a.ids.containsKey(other.id)&&a.ids.get(other.id)!=r||a.keys.containsKey(other.key)&&a.keys.get(other.key)!=r)){
     skipped++;continue;
    }
    if(other==null||!r.meta.optString("hash").equals(other.meta.optString("hash")))changes.add(new Change(r,other));
   }
   for(Row r:b.rows)if(!seen.contains(r)){
    if(b.ambiguous.contains(r)||a.keys.containsKey(r.key)||a.ids.containsKey(r.id))skipped++;
    else changes.add(new Change(null,r));
   }
  }
  String summary(boolean host){
   int send=0,get=0,conflicts=0;
   for(Change c:changes)if(c.conflict())conflicts++;else if(c.source==(host?1:2))send++;else get++;
   return "Новых на этом телефоне — "+get+"\nНовых на втором — "+send+"\nРазличаются — "+conflicts+
    (skipped==0?"":"\nПропущено неоднозначных совпадений — "+skipped);
  }
 }
 // Stage changes in separate arrays. Existing records and device preferences stay untouched.
 static class Stage {
  final JSONObject next;
  final JSONArray cards,shops;
  Stage(JSONObject db)throws Exception{
   next=Main.copyFields(db);cards=array(db.optJSONArray("cards"));next.put("cards",cards);
   shops=new JSONArray();JSONArray old=db.optJSONArray("shops");
   if(old!=null){
    for(int i=0;i<old.length();i++){
     JSONObject s=Main.copyFields(old.getJSONObject(i));s.put("items",array(s.getJSONArray("items")));shops.put(s);
    }
    next.put("shops",shops);
   }
  }
  JSONArray target(String shop)throws Exception{
   if(shop.isEmpty())return cards;
   for(int i=0;i<shops.length();i++){
    JSONObject s=shops.getJSONObject(i);
    if(shopKey(shop).equals(shopKey(s.getString("name"))))return s.getJSONArray("items");
   }
   JSONArray a=new JSONArray();shops.put(new JSONObject().put("name",shop).put("items",a));next.put("shops",shops);return a;
  }
  void receive(Row src,Row dest,JSONObject data)throws Exception{
   JSONObject item=fields(data);
   check(!item.getString("name").trim().isEmpty());
   if(!item.optString("data").isEmpty())check(Arrays.asList(Core.types).contains(item.getString("format")));
   item.put("id",src.meta.getString("id"));
   String shop=src.meta.getString("shop");
   Row verified=Row.from(item,shop);
   check(verified.key.equals(src.key)&&verified.label().equals(src.label())&&
     verified.meta.getString("hash").equals(src.meta.getString("hash")));
   for(String k:new String[]{"front","back","logo"})if(item.has(k)){
    byte[] image=android.util.Base64.decode(item.getString(k),2);
    android.graphics.BitmapFactory.Options bounds=new android.graphics.BitmapFactory.Options();
    bounds.inJustDecodeBounds=true;
    android.graphics.BitmapFactory.decodeByteArray(image,0,image.length,bounds);
    check(bounds.outWidth>0&&bounds.outHeight>0&&bounds.outWidth<=4096&&bounds.outHeight<=4096);
   }
   JSONArray list=target(shop);
   if(dest==null){
    if(src.meta.optBoolean("private"))item.put("private",true);
    item.put("created",System.currentTimeMillis());list.put(item);return;
   }
   for(String k:new String[]{"id","star","created","last","uses","history","private"})
    if(dest.local.has(k))item.put(k,dest.local.get(k));
   if(src.meta.optBoolean("private"))item.put("private",true);
   for(int i=0;i<list.length();i++)if(list.get(i)==dest.local){list.put(i,item);return;}
   throw new IOException("Record changed");
  }
 }
 final DataInputStream in;
 final DataOutputStream out;
 final boolean host;
 final Client client;
 int received,sent;
 Sync(InputStream input,OutputStream output,boolean first,Client ui){
  in=new DataInputStream(new BufferedInputStream(input));out=new DataOutputStream(new BufferedOutputStream(output));host=first;client=ui;
 }
 void write(String s)throws Exception{
  byte[] bytes=s.getBytes(UTF_8);check(bytes.length<=FRAME&&(sent+=bytes.length)<=LIMIT);
  out.writeInt(bytes.length);out.write(bytes);out.flush();
 }
 String read()throws Exception{
  int n=in.readInt();check(n>0&&n<=FRAME&&(received+=n)<=LIMIT);
  byte[] b=new byte[n];in.readFully(b);return new String(b,UTF_8);
 }
 void barrier(int phase)throws Exception{out.writeInt(phase);out.flush();check(in.readInt()==phase);}
 void run(JSONObject db,boolean wantCoupons)throws Exception{
  barrier(MAGIC);
  boolean hasPin=!db.optString("pin").isEmpty();
  out.writeBoolean(wantCoupons);out.writeBoolean(hasPin);out.flush();
  boolean remoteCoupons=in.readBoolean(),remotePin=in.readBoolean();
  boolean coupons=wantCoupons&&remoteCoupons,privateOK=hasPin&&remotePin;
  byte[] mine=Core.random(32),peer=new byte[32],commit=new byte[32];
  out.write(hash(mine));out.flush();in.readFully(commit);
  out.write(mine);out.flush();in.readFully(peer);check(MessageDigest.isEqual(hash(peer),commit));
  byte[] pair=new byte[64];System.arraycopy(mine,0,pair,host?0:32,32);System.arraycopy(peer,0,pair,host?32:0,32);
  int code=java.nio.ByteBuffer.wrap(hash(pair)).getInt()&0x7fffffff;
  client.verify(String.format(Locale.ROOT,"%06d",code%1000000),coupons);
  barrier(1);
  client.progress("Сравниваем записи…");
  ListData local=ListData.local(db,coupons,privateOK),remote=new ListData();
  if(host)write(local.manifest().toString());
  JSONArray meta=new JSONArray(read());
  if(!host)write(local.manifest().toString());
  for(int i=0;i<meta.length();i++){
   Row r=new Row(meta.getJSONObject(i),null);
   check((coupons||r.scope.isEmpty())&&(privateOK||!r.meta.optBoolean("private")));remote.add(r);
  }
  // Never send a protected record to a device without a PIN. Also suppress
  // incoming copies of hidden cards by index, without disclosing their fields.
  if(hasPin!=remotePin){
   ListData visible=new ListData();
   if(hasPin){
    Set<String> ids=new HashSet<>(),keys=new HashSet<>();
    JSONArray cards=db.getJSONArray("cards");
    for(int i=0;i<cards.length();i++)if(cards.getJSONObject(i).optBoolean("private")){
     Row hidden=Row.from(cards.getJSONObject(i),"");ids.add(hidden.id);keys.add(hidden.key);
    }
    for(Row r:remote.rows){
     boolean ok=!ids.contains(r.id)&&!keys.contains(r.key);
     out.writeBoolean(ok);if(ok)visible.add(r);
    }
    out.flush();remote=visible;
   }else{
    for(Row r:local.rows)if(in.readBoolean())visible.add(r);
    local=visible;
   }
  }
  Plan plan=host?new Plan(local,remote):new Plan(remote,local);
  if(host){
   client.review(plan,true);
   out.writeInt(plan.changes.size());
   for(Change c:plan.changes)out.writeByte(c.source);
   out.flush();
  }else{
   client.progress("На первом телефоне выбирают версии. Затем вы сможете проверить обмен.");
   check(in.readInt()==plan.changes.size());
   for(Change c:plan.changes){int pick=in.readUnsignedByte();check(c.conflict()?pick<=2:pick==c.source);c.source=pick;}
   client.review(plan,false);
  }
  barrier(2);
  Stage stage=null;
  int count=0,total=0;
  for(Change c:plan.changes)if(c.source!=0)total++;
  for(Change c:plan.changes)if(c.source!=0){
   client.progress("Обмен · "+(++count)+" из "+total);
   if(c.source==(host?1:2))write(fields(c.source().local).toString());
   else{
    if(stage==null)stage=new Stage(db);
    stage.receive(c.source(),host?c.a:c.b,new JSONObject(read()));
   }
  }
  barrier(3);
  if(stage!=null)check(client.commit(stage.next));
  barrier(4);
 }
}
