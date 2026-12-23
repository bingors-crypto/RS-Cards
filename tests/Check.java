// Copyright (c) Bingo R.S. | SPDX-License-Identifier: MIT
package kz.rs.cards;
import java.util.*;
import com.google.zxing.common.*;
class Check{
 public static void main(String[] args)throws Exception{
 String[] data={"Карта № 123","001234567890","4006381333931","96385074","ABC123","12345678","036000291452","04252614","RS01234","RS01234","RS01234","ABC123","123456"};
 for(int i=0;i<data.length;i++){
 String t=Core.types[i]; BitMatrix m=Core.encode(t,data[i],1000,460);
 int w=m.getWidth()+80,h=m.getHeight()+80;int[] p=new int[w*h];Arrays.fill(p,-1);
 for(int y=0;y<h-80;y++)for(int x=0;x<w-80;x++)if(m.get(x,y))p[(y+40)*w+x+40]=0xff000000;
 String r=Core.decode(p,w,h).getText();
 if(!r.equals(data[i]))throw new AssertionError(t+" "+r);
 System.out.println(t+" OK");
 }
 for(String[] sample:new String[][]{{"EAN_13","4006381333932"},{"EAN_8","123"},{"ITF","123"},{"CODE_128",""}}){
 try{Core.encode(sample[0],sample[1],960,340);throw new AssertionError("Invalid input accepted");}catch(IllegalArgumentException ok){}
 }
 for(int angle:new int[]{0,90,180,270}){
  BitMatrix m=Core.encode("CODE_128","00123456789",768,320);
  int w=m.getWidth(),h=m.getHeight();byte[] raw=new byte[w*h];
  for(int y=0;y<h;y++)for(int x=0;x<w;x++){
   int pos=angle==90?(w-1-x)*h+y:angle==270?x*h+h-1-y:angle==180?w*h-1-y*w-x:y*w+x;
   raw[pos]=m.get(x,y)?0:(byte)255;
  }
  boolean side=angle%180!=0;
  if(!Core.frame(raw,side?h:w,side?w:h,angle).getText().equals("00123456789"))throw new AssertionError(angle);
 }
 System.out.println("Camera rotations OK");
 byte[] salt=Core.random(16);
 if(Arrays.equals(Core.derive("1234",salt),Core.derive("4321",salt)))throw new AssertionError();
 if(!Arrays.equals(Core.derive("1234",salt),Core.derive("1234",salt)))throw new AssertionError();
 System.out.println("Invalid codes rejected; PIN derivation OK");
 byte[] b=Core.random(20480),e=Core.backup("Password42",b,true);
 if(!Arrays.equals(b,Core.backup("Password42",e,false)))throw new AssertionError();
 try{Core.backup("bad",e,false);throw new AssertionError();}catch(java.security.GeneralSecurityException ok){}
 for(int length:new int[]{0,1,19,47,48,e.length-1}){
  try{Core.backup("Password42",Arrays.copyOf(e,length),false);throw new AssertionError("Truncated backup accepted");}catch(IllegalArgumentException|java.security.GeneralSecurityException ok){}
 }
 e[64]^=2;try{Core.backup("Password42",e,false);throw new AssertionError();}catch(java.security.GeneralSecurityException ok){}
 System.out.println("Backup, wrong password and tamper tests OK");
 }
}
