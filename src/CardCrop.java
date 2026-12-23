// Copyright (c) Bingo R.S. | SPDX-License-Identifier: MIT
package kz.rs.cards;

import android.graphics.*;
import android.view.*;
import android.widget.*;
import org.json.JSONObject;
import static kz.rs.cards.Main.*;

final class CardCrop {
 final Main a;
 final JSONObject target;
 final int slot;
 final Bitmap original;
 final boolean existing;
 Bitmap source,preview;
 float[] corners;
 boolean rectangle,standard;
 int turns;
 Board board;

 CardCrop(Main owner,int side,Bitmap image,boolean saved){
  a=owner;slot=side;target=a.draft;original=image;existing=saved;
  reset();
 }
 static float[] bounds(int w,int h){return new float[]{0,0,w,0,w,h,0,h};}
 void reset(){
  source=original;turns=0;standard=false;preview=null;
  corners=bounds(source.getWidth(),source.getHeight());
 }
 static float distance(float[] p,int i,int j){return (float)Math.hypot(p[i]-p[j],p[i+1]-p[j+1]);}
 // Points are clockwise, in source pixels. Reject crossed, flat or collapsed selections.
 static boolean valid(float[] p,int w,int h){
  float min=Math.max(1,Math.min(w,h)*.025f);
  for(int i=0;i<8;i+=2){
   int j=(i+2)%8,k=(i+4)%8;
   if(!(p[i]>=0&&p[i]<=w&&p[i+1]>=0&&p[i+1]<=h))return false;
   float len=distance(p,i,j);
   float cross=(p[j]-p[i])*(p[k+1]-p[j+1])-(p[j+1]-p[i+1])*(p[k]-p[j]);
   if(len<min||cross<min*Math.max(len,distance(p,j,k)))return false;
  }
  return true;
 }
 static Bitmap rectify(Bitmap image,float[] p,boolean standard){
  if(!valid(p,image.getWidth(),image.getHeight()))throw new IllegalArgumentException();
  float w=Math.max(distance(p,0,2),distance(p,6,4));
  float h=Math.max(distance(p,0,6),distance(p,2,4));
  if(standard){if(w>=h)h=w/1.586f;else w=h/1.586f;}
  float scale=Math.min(1,1440f/Math.max(w,h));
  int width=Math.max(1,Math.round(w*scale)),height=Math.max(1,Math.round(h*scale));
  if(width==image.getWidth()&&height==image.getHeight()&&java.util.Arrays.equals(p,bounds(width,height)))return image;
  Matrix transform=new Matrix();
  if(!transform.setPolyToPoly(p,0,bounds(width,height),0,4))throw new IllegalArgumentException();
  Bitmap out=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
  Canvas c=new Canvas(out);c.drawColor(Color.WHITE);
  BitmapShader shader=new BitmapShader(image,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);
  shader.setLocalMatrix(transform);
  Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);paint.setShader(shader);
  c.drawRect(0,0,width,height,paint);
  return out;
 }
 void rotate(){
  int next=(turns+1)%4;
  float[] p=new float[8];
  for(int i=0;i<8;i+=2){int j=(i+2)%8;p[j]=source.getHeight()-corners[i+1];p[j+1]=corners[i];}
  Matrix m=new Matrix();m.setRotate(90*next);
  try{
   source=next==0?original:Bitmap.createBitmap(original,0,0,original.getWidth(),original.getHeight(),m,false);
   corners=p;turns=next;board.invalidate();
  }catch(OutOfMemoryError e){a.msg("Недостаточно памяти для поворота");}
 }
 boolean active(){return a.crop==this&&a.draft==target&&!a.isFinishing();}
 void back(){
  if(preview!=null){preview=null;show();}
  else{a.crop=null;a.editor();}
 }
 void render(boolean apply){
  Bitmap input=source,ready=preview;float[] p=corners.clone();boolean ratio=standard&&!rectangle;
  a.task(()->{
   Bitmap result=ready==null?rectify(input,p,ratio):ready;
   String encoded=apply&&!(existing&&result==original)?a.jpg(result):null;
   return ()->{
    if(!active())return;
    if(apply){
     if(encoded!=null)put(target,a.slots[slot],encoded);
     a.crop=null;a.editor();
    }else{preview=result;show();}
   };
  },"Не удалось выровнять фото. Проверьте положение углов.");
 }
 void setRectangle(boolean value){
  if(value&&!rectangle){
   standard=false;
   RectF box=new RectF();box.set(corners[0],corners[1],corners[0],corners[1]);
   for(int i=2;i<8;i+=2)box.union(corners[i],corners[i+1]);
   corners=new float[]{box.left,box.top,box.right,box.top,box.right,box.bottom,box.left,box.bottom};
  }
  rectangle=value;show();
 }
 void show(){
  if(!active())return;
  a.page("crop",preview==null?"Фото карты":"Результат",null,null);
  a.root.setBackgroundColor(a.base);
  a.root.removeViewAt(1);
  boolean wide=a.getResources().getConfiguration().orientation==2;
  LinearLayout area=a.box(wide);
  a.root.addView(area,new LinearLayout.LayoutParams(F,0,1));
  board=new Board();
  area.addView(board,new LinearLayout.LayoutParams(wide?0:F,wide?F:0,1));
  ScrollView scroll=new ScrollView(a);
  area.addView(scroll,new LinearLayout.LayoutParams(wide?a.dp(255):F,wide?F:W));
  LinearLayout panel=a.box(false);a.pad(panel,14,10);scroll.addView(panel);
  if(preview==null){
   TextView hint=a.add(panel,a.text(rectangle?"Потяните за угол рамки для обрезки.":"Совместите четыре точки с углами карты.",15,a.ink,false),F,W);
   hint.setGravity(Gravity.CENTER);a.gap(panel,8);
   LinearLayout modes=a.add(panel,a.box(true),F,W);
   mode(modes,"Обрезка",true);a.gap(modes,6);mode(modes,"Перспектива",false);
   LinearLayout tools=a.add(panel,a.box(true),F,W);
   a.flex(tools,a.link("↻  90°",this::rotate));
   a.flex(tools,a.link("Сброс",()->{reset();show();}));
   if(!rectangle)a.toggle(a.group(panel),null,"Пропорции карты",standard,v->standard=v);
   a.gap(panel,8);
   LinearLayout row=a.add(panel,a.box(true),F,W);
   a.flex(row,a.link("Просмотр",()->render(false)));a.gap(row,8);
   a.flex(row,a.button("Применить",()->render(true)));
  }else{
   a.add(panel,a.link("Изменить рамку",this::back),F,W);
   a.add(panel,a.button("Применить",()->render(true)),F,W);
  }
 }
 void mode(LinearLayout row,String name,boolean value){
  TextView v=a.flex(row,a.link(name,()->setRectangle(value)));
  v.setSingleLine();v.setAutoSizeTextTypeUniformWithConfiguration(11,15,1,2);
  v.setSelected(rectangle==value);
  v.setBackground(a.round(v.isSelected()?a.accent:a.panel,13));
  if(v.isSelected())v.setTextColor(a.dark?Color.BLACK:Color.WHITE);
 }
 final class Board extends View {
  final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
  final RectF rect=new RectF();
  final Path path=new Path();
  float scale,dx,dy;
  int selected=-1;
  Board(){
   super(a);setBackgroundColor(0xff101114);
   setContentDescription(preview==null?"Рамка фотографии карты":"Выровненное фото");
  }
  float x(int i){return rect.left+corners[i]*scale;}
  float y(int i){return rect.top+corners[i+1]*scale;}
  protected void onDraw(Canvas c){
   Bitmap b=preview==null?source:preview;
   float inset=a.dp(preview==null?19:8);
   scale=Math.min((getWidth()-2*inset)/b.getWidth(),(getHeight()-2*inset)/b.getHeight());
   if(scale<=0)return;
   float l=(getWidth()-b.getWidth()*scale)/2,t=(getHeight()-b.getHeight()*scale)/2;
   rect.set(l,t,getWidth()-l,getHeight()-t);
   ink.setStyle(Paint.Style.FILL);ink.setColor(Color.WHITE);c.drawBitmap(b,null,rect,ink);
   if(preview!=null)return;
   path.reset();path.moveTo(x(0),y(0));
   for(int i=2;i<8;i+=2)path.lineTo(x(i),y(i));path.close();
   c.save();c.clipOutPath(path);c.drawColor(0x94000000);c.restore();
   ink.setStyle(Paint.Style.STROKE);ink.setStrokeWidth(a.dp(3));ink.setColor(0x99000000);c.drawPath(path,ink);
   ink.setStrokeWidth(a.dp(1.6f));ink.setColor(0xffffce7b);c.drawPath(path,ink);
   ink.setStyle(Paint.Style.FILL);
   for(int i=0;i<8;i+=2){
    ink.setColor(0xff222222);c.drawCircle(x(i),y(i),a.dp(11),ink);
    ink.setColor(0xffffce7b);c.drawCircle(x(i),y(i),a.dp(9),ink);
    ink.setColor(0xff222222);c.drawCircle(x(i),y(i),a.dp(3),ink);
   }
   if(selected>=0)lens(c);
  }
  void lens(Canvas c){
   float radius=Math.min(a.dp(48),Math.min(getWidth(),getHeight())*.22f);
   float cx=x(selected)<getWidth()/2f?getWidth()-radius-12:radius+12,cy=radius+12;
   path.reset();path.addCircle(cx,cy,radius,Path.Direction.CW);
   c.save();c.clipPath(path);c.drawColor(0xff202020);c.translate(cx,cy);c.scale(2.6f,2.6f);c.translate(-x(selected),-y(selected));
   c.drawBitmap(source,null,rect,ink);c.restore();
   ink.setStyle(Paint.Style.STROKE);ink.setStrokeWidth(a.dp(2));ink.setColor(0xffffce7b);c.drawPath(path,ink);
   c.drawLine(cx-22,cy,cx+22,cy,ink);c.drawLine(cx,cy-22,cx,cy+22,ink);
  }
  public boolean onTouchEvent(MotionEvent e){
   if(preview!=null||scale<=0)return false;
   float u=e.getX(),v=e.getY();
   switch(e.getActionMasked()){
    case MotionEvent.ACTION_DOWN:
     float best=a.dp(38);selected=-1;
     for(int i=0;i<8;i+=2){
      float d=(float)Math.hypot(x(i)-u,y(i)-v);
      if(d<best){best=d;selected=i;}
     }
     if(selected<0)return false;
     dx=x(selected)-u;dy=y(selected)-v;invalidate();return true;
    case MotionEvent.ACTION_MOVE:
    case MotionEvent.ACTION_UP:
     if(selected<0)return false;
     float[] p=corners.clone();
     p[selected]=Math.max(0,Math.min(source.getWidth(),(u+dx-rect.left)/scale));
     p[selected+1]=Math.max(0,Math.min(source.getHeight(),(v+dy-rect.top)/scale));
     if(rectangle){p[6-selected]=p[selected];p[(selected^2)+1]=p[selected+1];}
     if(valid(p,source.getWidth(),source.getHeight()))corners=p;
     if(e.getActionMasked()==MotionEvent.ACTION_UP)selected=-1;
     invalidate();return true;
    default:selected=-1;invalidate();return true;
   }
  }
 }
}
