// Copyright (c) Bingo R.S. | SPDX-License-Identifier: MIT
package kz.rs.cards;
import android.content.Context;
import android.graphics.*;

import java.io.*;
import com.googlecode.tesseract.android.TessBaseAPI;
import com.google.zxing.*;

final class Receipt {
 static Bitmap frame(byte[] y,int w,int h,int angle){
  int[] pixels=new int[w*h];
  for(int i=0;i<pixels.length;i++)pixels[i]=0xff000000|(y[i]&255)*65793;
  Bitmap b=Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888);
  if(angle%360==0)return b;
  Matrix rotation=new Matrix();rotation.postRotate(angle);
  return Bitmap.createBitmap(b,0,0,w,h,rotation,true);
 }
 static boolean fiscal(String s){
  return s.contains("fn=")&&s.contains("fp=")&&s.contains("i=");
 }
 static Result barcode(Bitmap b){
  int w=b.getWidth(),h=b.getHeight();int[] px=new int[w*h];b.getPixels(px,0,w,0,0,w,h);
  try{Result r=Core.decode(px,w,h);if(!fiscal(r.getText()))return r;}catch(Exception ignored){}
  for(int bottom:new int[]{h,h*2/3})try{
   int top=Math.max(0,bottom-h/2);
   Result r=Core.decode(java.util.Arrays.copyOfRange(px,w*top,w*bottom),w,bottom-top);
   if(!fiscal(r.getText())){
    ResultPoint[] pts=r.getResultPoints();
    if(pts!=null)for(int i=0;i<pts.length;i++)if(pts[i]!=null)pts[i]=new ResultPoint(pts[i].getX(),pts[i].getY()+top);
    return r;
   }
  }catch(Exception ignored){}
  return null;
 }
 static synchronized String read(Context ctx,Bitmap src)throws IOException{
  File parent=new File(ctx.getFilesDir(),"ocr-v1"),dir=new File(parent,"tessdata");
  File model=new File(dir,"rus.traineddata");
  if(model.length()!=3861738){
   if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException();
   try(InputStream in=ctx.getAssets().open("rus.traineddata");OutputStream out=new FileOutputStream(model)){
    byte[] buf=new byte[32768];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
   }
  }
  TessBaseAPI engine=new TessBaseAPI();
  try{
   if(!engine.init(parent.getAbsolutePath()+"/","rus"))throw new IOException();
   engine.setPageSegMode(6);
   float scale=Math.min(2f,Math.min(1500f/src.getWidth(),2300f/src.getHeight()));
   Bitmap image=Bitmap.createBitmap(Math.max(1,(int)(src.getWidth()*scale)),Math.max(1,(int)(src.getHeight()*scale)),Bitmap.Config.ARGB_8888);
   Canvas c=new Canvas(image);c.drawColor(Color.WHITE);
   Paint p=new Paint(3);ColorMatrix m=new ColorMatrix();m.setSaturation(0);
   p.setColorFilter(new ColorMatrixColorFilter(m));c.drawBitmap(src,null,new Rect(0,0,image.getWidth(),image.getHeight()),p);
   engine.setImage(image);String text=engine.getUTF8Text();return text==null?"":text;
  }finally{engine.recycle();}
 }
 static String compact(String line){
  return line.replaceAll("\\s+","");
 }
 static boolean repeats(String line,String code){
  String a=compact(line),b=compact(code);
  if(a.equals(b))return true;
  if(!b.matches("[0-9]+"))return false;
  // Only fold digit lookalikes for a completely numeric barcode.
  return a.replaceAll("[ОоOo]","0").replaceAll("[Il|І]","1").equals(b);
 }
 static String caption(String text,String code){
  boolean first=true;
  for(String raw:text.split("[\\r\\n]+")){
   String line=raw.replaceAll("\\s+"," ").trim();
   if(line.isEmpty())continue;
   if(first&&repeats(line,code)){first=false;continue;}
   return line;
  }
  return "";
 }
 static int transitions(com.google.zxing.common.BitMatrix m,int left,int right,int y){
  int edges=0;boolean prev=m.get(left,y);
  for(int x=left+1;x<right;x++){boolean next=m.get(x,y);if(next!=prev)edges++;prev=next;}
  return edges;
 }
 static Bitmap below(Bitmap image,Result r)throws Exception{
  if(r==null||fiscal(r.getText()))return null;
  ResultPoint[] points=r.getResultPoints();
  if(points==null||points.length<2)return null;
  int w=image.getWidth(),h=image.getHeight(),x0=w,x1=0,y0=h,y1=0;
  for(ResultPoint p:points)if(p!=null){
   int x=Math.round(p.getX()),y=Math.round(p.getY());
   x0=Math.min(x0,x);x1=Math.max(x1,x);y0=Math.min(y0,y);y1=Math.max(y1,y);
  }
  x0=Math.max(0,x0);x1=Math.min(w-1,x1);y1=Math.min(h-1,y1);
  int span=x1-x0;
  if(span<12||y1<0)return null;
  int[] pixels=new int[w*h];image.getPixels(pixels,0,w,0,0,w,h);
  com.google.zxing.common.BitMatrix m=new com.google.zxing.common.HybridBinarizer(new RGBLuminanceSource(w,h,pixels)).getBlackMatrix();
  // For a linear code ZXing reports the scan line, not the bottom of the bars.
  int bottom=y1;
  int edges=transitions(m,x0,x1,y1);
  int quiet=Math.max(3,span/160);
  if(y1-y0<Math.max(4,span/8)&&edges>=10){
   int threshold=Math.max(8,edges*55/100);
   for(int y=y1+1;y<h&&y-bottom<=quiet;y++){
    if(transitions(m,x0,x1,y)>=threshold)bottom=y;
   }
  }else if(r.getBarcodeFormat()==BarcodeFormat.QR_CODE){
   bottom=Math.min(h-1,y1+Math.max(1,span/14));
  }
  int top=bottom+1;
  int left=Math.max(0,x0-span/2),right=Math.min(w,x1+span/2);
  int limit=Math.min(h,top+Math.max(120,span*3/4));
  // Discard residual guard bars; stop before a subsequent barcode.
  int run=0,runStart=0;
  for(int y=top;y<limit;y++){
   int count=transitions(m,x0,x1,y);
   if(count>=Math.max(18,edges*2/3)&&count<=edges*2+10){
    if(run++==0)runStart=y;
    if(run>=Math.max(15,span/11)){limit=runStart;break;}
   }else run=0;
  }
  if(limit-top<10)return null;
  return Bitmap.createBitmap(image,left,top,right-left,limit-top);
 }
 static String label(Context context,Bitmap image,Result result)throws Exception{
  Bitmap region=below(image,result);
  if(region==null)return "";
  return caption(read(context,region),result.getText());
 }
}
