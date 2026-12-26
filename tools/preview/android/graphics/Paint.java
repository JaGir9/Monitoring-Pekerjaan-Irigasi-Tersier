package android.graphics;
import java.awt.*;
public class Paint{
 public static final int ANTI_ALIAS_FLAG=1;
 public enum Style{FILL,STROKE}
 int color=0xFF000000; float textSize=12, strokeWidth=1; boolean bold; Style style=Style.FILL; PathEffect effect;
 public Paint(){} public Paint(int flags){}
 public void setColor(int c){color=c;} public int getColor(){return color;}
 public void setTextSize(float s){textSize=s;} public float getTextSize(){return textSize;}
 public void setFakeBoldText(boolean b){bold=b;}
 public void setStyle(Style s){style=s;} public Style getStyle(){return style;}
 public void setStrokeWidth(float w){strokeWidth=w;}
 public void setPathEffect(PathEffect e){effect=e;}
 Font font(){return new Font("SansSerif",bold?Font.BOLD:Font.PLAIN,Math.max(1,Math.round(textSize)));}
 public float measureText(String t){
   java.awt.image.BufferedImage img=new java.awt.image.BufferedImage(1,1,java.awt.image.BufferedImage.TYPE_INT_ARGB);
   Graphics2D g=img.createGraphics(); g.setFont(font());
   float w=g.getFontMetrics().stringWidth(t); g.dispose();
   // Skala halus agar ukuran pecahan ikut terhitung.
   return w*Math.max(1f,textSize)/Math.max(1,Math.round(textSize));
 }
}
