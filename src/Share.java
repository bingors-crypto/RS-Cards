// Copyright (c) Bingo R.S. | SPDX-License-Identifier: MIT
package kz.rs.cards;
import android.content.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.database.*;
import java.io.*;
public class Share extends ContentProvider {
 public boolean onCreate(){return true;}
 public String getType(Uri u){return file(u).getName().endsWith(".jpg")?"image/jpeg":"image/png";}
 private File file(Uri u){
  String name=u.getLastPathSegment();
  if(name==null||!name.matches("[a-f0-9-]{36}\\.(png|jpg)"))throw new SecurityException();
  return new File(getContext().getCacheDir(),name);
 }
 public ParcelFileDescriptor openFile(Uri u,String mode)throws FileNotFoundException{
  if(!mode.equals("r")&&file(u).getName().endsWith(".jpg"))return ParcelFileDescriptor.open(file(u),ParcelFileDescriptor.MODE_CREATE|ParcelFileDescriptor.MODE_READ_WRITE|ParcelFileDescriptor.MODE_TRUNCATE); if(!mode.equals("r"))throw new SecurityException();
  return ParcelFileDescriptor.open(file(u),ParcelFileDescriptor.MODE_READ_ONLY);
 }
 public Cursor query(Uri u,String[] p,String s,String[] a,String o){
  File f=file(u); MatrixCursor c=new MatrixCursor(new String[]{"_display_name","_size"});c.addRow(new Object[]{f.getName(),f.length()});return c;
 }
 public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
 public int update(Uri u,ContentValues v,String s,String[] a){return 0;}
 public int delete(Uri u,String s,String[] a){return 0;}
}
