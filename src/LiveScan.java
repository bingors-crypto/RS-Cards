// Copyright (c) Bingo R.S. | SPDX-License-Identifier: MIT
package kz.rs.cards;
import android.graphics.*;
import android.hardware.Camera;
import android.view.*;
import android.widget.*;
import com.google.zxing.Result;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

// One frame in flight. No image is written to storage.
final class LiveScan extends FrameLayout implements TextureView.SurfaceTextureListener {
 private final Main owner;
 private final TextureView preview;
 private final ExecutorService worker=Executors.newSingleThreadExecutor();
 private final AtomicBoolean decoding=new AtomicBoolean();
 private Camera camera;
 private boolean closed;
 private int angle,width,height;
 LiveScan(Main a){
  super(a);owner=a;setBackgroundColor(Color.BLACK);
  preview=new TextureView(a);
  addView(preview,new LayoutParams(-1,-1,Gravity.CENTER));
  preview.setSurfaceTextureListener(this);
 }
 public void onSurfaceTextureAvailable(SurfaceTexture s,int w,int h){
  if(closed)return;
  try{
   Camera.CameraInfo info=new Camera.CameraInfo();
   int index=0;
   for(;index<Camera.getNumberOfCameras();index++){
    Camera.getCameraInfo(index,info);
    if(info.facing==Camera.CameraInfo.CAMERA_FACING_BACK)break;
   }
   camera=Camera.open(index);
   Camera.Parameters p=camera.getParameters();
   Camera.Size best=p.getPreviewSize();
   for(Camera.Size size:p.getSupportedPreviewSizes()){
    if(Math.abs(size.width*size.height-921600)<Math.abs(best.width*best.height-921600))best=size;
   }
   width=best.width;height=best.height;p.setPreviewSize(width,height);
   p.setPreviewFormat(ImageFormat.NV21);
   if(p.getSupportedFocusModes().contains("continuous-picture"))p.setFocusMode("continuous-picture");
   camera.setParameters(p);
   angle=(info.orientation+360-owner.getDisplay().getRotation()*90)%360;
   camera.setDisplayOrientation(angle);
   resize(getWidth(),getHeight());
   camera.setPreviewTexture(s);
   camera.setErrorCallback((code,c)->fail());
   camera.setPreviewCallback((data,c)->{
    if(closed||data==null||!decoding.compareAndSet(false,true))return;
    worker.execute(()->{
     try{
      Result result=Core.frame(data,width,height,angle);
      owner.runOnUiThread(()->{
       if(closed||owner.live!=this)return;
       if(owner.tab==4){if(!Receipt.fiscal(result.getText()))owner.scanCoupon(result,data,width,height,angle);}
       else owner.scanned(result);
      });
     }catch(Exception ignored){}finally{decoding.set(false);}
    });
   });
   camera.startPreview();
  }catch(Exception e){fail();}
 }
 private void resize(int w,int h){
  if(width==0||w==0||h==0)return;
  int x=angle%180==0?width:height,y=angle%180==0?height:width;
  float scale=Math.min(w/(float)x,h/(float)y);
  preview.setLayoutParams(new LayoutParams(Math.round(x*scale),Math.round(y*scale),Gravity.CENTER));
 }
 protected void onSizeChanged(int w,int h,int oldW,int oldH){resize(w,h);}
 public void onSurfaceTextureSizeChanged(SurfaceTexture s,int w,int h){}
 public void onSurfaceTextureUpdated(SurfaceTexture s){}
 public boolean onSurfaceTextureDestroyed(SurfaceTexture s){close();return true;}
 private void fail(){
  post(()->{if(owner.live==this){owner.editor();owner.msg("Камера недоступна. Выберите фото или введите номер");}});
 }
 void close(){
  closed=true;worker.shutdownNow();
  if(camera!=null){
   try{camera.setPreviewCallback(null);camera.stopPreview();}catch(RuntimeException ignored){}
   camera.release();camera=null;
  }
 }
}
