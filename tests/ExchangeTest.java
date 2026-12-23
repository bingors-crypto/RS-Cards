// Copyright (c) Bingo R.S. | SPDX-License-Identifier: MIT
package kz.rs.cards;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

final class ExchangeTest {
 static void check(boolean b){if(!b)throw new AssertionError("Bluetooth test failed");}
 static JSONObject card(String n,String name)throws Exception{
  return new JSONObject().put("id",UUID.randomUUID().toString()).put("format","CODE_128").put("data",n).put("name",name);
 }
 static JSONObject state(int theme)throws Exception{
  return new JSONObject().put("theme",theme).put("wall",theme+18).put("cards",new JSONArray()).put("pin","local"+theme);
 }
 static class Side implements Sync.Client {
  JSONObject state;
  String code;
  boolean coupons,stop,decline;
  int pick=1,commits,count=-1;
  Side(JSONObject db){state=db;}
  public void verify(String s,boolean include)throws Exception{code=s;coupons=include;if(stop)throw new IOException();}
  public void review(Sync.Plan p,boolean host)throws Exception{
   count=p.changes.size();
   if(decline)throw new IOException();
   for(Sync.Change c:p.changes)if(c.conflict()&&host)c.source=pick;
  }
  public void progress(String s){}
  public boolean commit(JSONObject next){state=next;commits++;return true;}
  JSONArray cards()throws Exception{return state.getJSONArray("cards");}
  void run(InputStream in,OutputStream out,boolean host,boolean enabled)throws Exception{
   try(InputStream i=in;OutputStream o=out){new Sync(i,o,host,this).run(state,enabled);}
  }
 }
 static void pair(Side a,Side b,boolean couponsA,boolean couponsB)throws Exception{
  PipedInputStream ia=new PipedInputStream(32768),ib=new PipedInputStream(32768);
  PipedOutputStream oa=new PipedOutputStream(ib),ob=new PipedOutputStream(ia);
  ExecutorService ex=Executors.newFixedThreadPool(2);
  try{
   Future<?> x=ex.submit(()->{a.run(ia,oa,true,couponsA);return null;});
   Future<?> y=ex.submit(()->{b.run(ib,ob,false,couponsB);return null;});
   x.get(18,TimeUnit.SECONDS);y.get(18,TimeUnit.SECONDS);
   check(a.code.length()==6&&a.code.equals(b.code)&&a.count==b.count);
  }finally{ia.close();ib.close();ex.shutdownNow();}
 }
 static void test(Main app)throws Exception{
  Side a=new Side(state(1)),b=new Side(state(2));
  for(int j=0;j<35;j++){
   if(j<30)a.cards().put(card("00"+j,"Store "+j));
   if(j>=10)b.cards().put(card("00"+j,"Store "+j));
  }
  String pic=app.jpg(app.barcode(card("1234567890","Sample")));
  a.cards().getJSONObject(0).put("logo",pic).put("front",pic).put("back",pic).put("uses",47);
  a.state.put("shops",new JSONArray().put(new JSONObject().put("name","Market").put("items",new JSONArray().put(card("222","Coupon").put("usedAt",17)))));
  pair(a,b,true,false);
  check(a.cards().length()==35&&b.cards().length()==35&&!b.state.has("shops")&&!a.coupons&&a.count==15);
  check(b.cards().getJSONObject(25).getString("logo").equals(pic)&&!b.cards().getJSONObject(25).has("uses"));
  check(b.state.getInt("wall")==20&&a.state.getInt("wall")==19&&b.state.getString("pin").equals("local2"));
  pair(a,b,true,true);
  check(a.count==1&&b.state.getJSONArray("shops").getJSONObject(0).getJSONArray("items").getJSONObject(0).getInt("usedAt")==17);
  pair(a,b,true,true);check(a.count==0&&a.commits==1&&b.commits==2);
  JSONObject c=b.cards().getJSONObject(0);c.put("name","Guest").put("star",true);
  String id=c.getString("id");a.pick=0;pair(a,b,false,false);check(a.count==1&&a.cards().getJSONObject(10).getString("name").equals("Store 10"));
  a.pick=1;pair(a,b,false,false);
  c=b.cards().getJSONObject(0);check(c.getString("name").equals("Store 10")&&c.getBoolean("star")&&id.equals(c.getString("id")));
  c.put("note","Guest note");a.pick=2;pair(a,b,false,false);check(a.cards().getJSONObject(10).getString("note").equals("Guest note"));
  a=new Side(state(1));b=new Side(state(2));b.state.remove("pin");
  a.cards().put(card("111-22","Private").put("private",true)).put(card("000","Private2").put("private",true));
  b.cards().put(card("11122","Local"));
  pair(b,a,true,true);check(a.count==0&&b.cards().length()==1&&a.cards().length()==2);
  b.state.put("pin","other");a.pick=0;pair(a,b,false,false);
  check(b.cards().length()==2&&b.cards().getJSONObject(1).getBoolean("private"));
  a=new Side(state(1));b=new Side(state(2));b.cards().put(card("567","Data"));
  a.stop=true;
  try{pair(a,b,true,true);throw new AssertionError();}catch(ExecutionException expected){}
  check(a.commits==0&&b.commits==0&&b.count<0);
  a.stop=false;b.decline=true;
  try{pair(a,b,true,true);throw new AssertionError();}catch(ExecutionException expected){}
  check(a.commits==0&&b.commits==0&&a.cards().length()==0);
  a=new Side(state(1));b=new Side(state(2));
  a.cards().put(card("001 234","A")).put(card("009","B"));
  b.cards().put(card("001-234","C").put("id",a.cards().getJSONObject(1).getString("id")));
  pair(a,b,false,false);check(a.count==0&&a.commits==0&&b.commits==0);
  a=new Side(state(1));b=new Side(state(2));
  for(int j=0;j<120;j++)a.cards().put(card("1234567"+j,"Card "+j));
  pair(a,b,false,false);check(a.commits==0&&b.commits==1&&b.cards().length()==120);
  pair(b,a,false,false);check(a.count==0&&a.commits==0&&b.commits==1);
  a=new Side(state(1));b=new Side(state(2));
  a.cards().put(card("121","OK")).put(card("122","Bad").put("front","AQID"));
  try{pair(a,b,false,false);throw new AssertionError();}catch(ExecutionException expected){}
  check(b.commits==0&&b.cards().length()==0);
  try{new Sync(new ByteArrayInputStream(new byte[]{127,-1,-1,-1}),new ByteArrayOutputStream(),true,a).read();throw new AssertionError();}catch(IOException expected){}
 }
}
