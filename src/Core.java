// Copyright (c) Bingo R.S. | SPDX-License-Identifier: MIT
package kz.rs.cards;
import java.util.*;
import java.security.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import java.nio.charset.StandardCharsets;
import com.google.zxing.*;
import com.google.zxing.common.*;
public final class Core {
 static final String[] types={"QR_CODE","CODE_128","EAN_13","EAN_8","CODE_39","ITF","UPC_A","UPC_E","DATA_MATRIX","PDF_417","AZTEC","CODE_93","CODABAR"};
 static BitMatrix encode(String type,String data,int width,int height)throws Exception{
  BarcodeFormat fmt=BarcodeFormat.valueOf(type);
  EnumMap<EncodeHintType,Object> hints=new EnumMap<>(EncodeHintType.class);
  if(Arrays.asList("QR_CODE","AZTEC","PDF_417","DATA_MATRIX").contains(type)){
   hints.put(EncodeHintType.CHARACTER_SET,"UTF-8");
   if(type.equals("DATA_MATRIX"))hints.put(EncodeHintType.DATA_MATRIX_COMPACT,true);
  }
  int n=data.length();
  if(n==0||n>2500||type.equals("EAN_13")&&n!=13||type.equals("UPC_A")&&n!=12||(type.equals("UPC_E")||type.equals("EAN_8"))&&n!=8)throw new IllegalArgumentException();
  BitMatrix m=new MultiFormatWriter().encode(data,fmt,width,height,hints);
  if(m.getWidth()>width*2||m.getHeight()>height*2)throw new IllegalArgumentException();
  return m;
 }
 static Result decode(int[] px,int w,int h)throws Exception{
  return read(new RGBLuminanceSource(w,h,px));
 }
 static Result frame(byte[] y,int w,int h,int rotation)throws Exception{
  if(rotation==90||rotation==270){
   byte[] upright=new byte[w*h];
   for(int r=0;r<h;r++)for(int x=0;x<w;x++){
    int dest=x*h+h-1-r;
    upright[rotation==90?dest:w*h-1-dest]=y[r*w+x];
   }
   y=upright;int tmp=w;w=h;h=tmp;
  }else if(rotation==180){
   byte[] flipped=new byte[w*h];for(int i=0;i<flipped.length;i++)flipped[flipped.length-i-1]=y[i];y=flipped;
  }
  return read(new PlanarYUVLuminanceSource(y,w,h,0,0,w,h,false));
 }
 static Result read(LuminanceSource source)throws Exception{
  Map<DecodeHintType,Object> hints=new EnumMap<>(DecodeHintType.class);
  hints.put(DecodeHintType.TRY_HARDER,true);
  hints.put(DecodeHintType.ALSO_INVERTED,true);
  List<BarcodeFormat> formats=new ArrayList<>();
  for(String t:types)formats.add(BarcodeFormat.valueOf(t));
  hints.put(DecodeHintType.POSSIBLE_FORMATS,formats);
  return new MultiFormatReader().decode(new BinaryBitmap(new HybridBinarizer(source)),hints);
 }
 static byte[] random(int n){byte[] b=new byte[n];new SecureRandom().nextBytes(b);return b;}
 static byte[] derive(String pass,byte[] salt)throws Exception{
  PBEKeySpec p=new PBEKeySpec(pass.toCharArray(),salt,210000,256);
  try{return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(p).getEncoded();}finally{p.clearPassword();}
 }
 static byte[] crypt(SecretKey k,byte[] input,boolean enc)throws Exception{
  Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
  if(enc){
   c.init(Cipher.ENCRYPT_MODE,k);
   byte[] out=new byte[12+input.length+16];
   System.arraycopy(c.getIV(),0,out,0,12); c.doFinal(input,0,input.length,out,12);return out;
  }
  c.init(Cipher.DECRYPT_MODE,k,new GCMParameterSpec(128,input,0,12));
  return c.doFinal(input,12,input.length-12);
 }
 static byte[] backup(String pass,byte[] in,boolean enc)throws Exception{
  byte[] magic="RSC1".getBytes(StandardCharsets.US_ASCII);
  if(!enc&&(in.length<48||!Arrays.equals(magic,Arrays.copyOf(in,4))))throw new IllegalArgumentException();
  byte[] salt=enc?random(16):Arrays.copyOfRange(in,4,20);
  SecretKey key=new SecretKeySpec(derive(pass,salt),"AES");
  if(!enc)return crypt(key,Arrays.copyOfRange(in,20,in.length),false);
  byte[] body=crypt(key,in,true),out=new byte[20+body.length];
  System.arraycopy(magic,0,out,0,4);System.arraycopy(salt,0,out,4,16);System.arraycopy(body,0,out,20,body.length);return out;
 }
}
