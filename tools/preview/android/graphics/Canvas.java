package android.graphics;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
public class Canvas{
 final BufferedImage image; final Graphics2D g; final int w,h; final double scale;
 final Deque<AffineTransform> transforms=new ArrayDeque<>();
 final Deque<Shape> clips=new LinkedList<>();
 public Canvas(BufferedImage image,double scale){
   this.image=image; this.scale=scale;
   w=(int)Math.round(image.getWidth()/scale); h=(int)Math.round(image.getHeight()/scale);
   g=image.createGraphics();
   g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
   g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
   g.scale(scale,scale);
 }
 public BufferedImage image(){g.dispose();return image;}
 private void apply(Paint p){
   g.setColor(new java.awt.Color(p.color,true));
   float sw=Math.max(0.6f,p.strokeWidth);
   if(p.effect instanceof DashPathEffect){
     float[] d=((DashPathEffect)p.effect).intervals;
     g.setStroke(new BasicStroke(sw,BasicStroke.CAP_BUTT,BasicStroke.JOIN_MITER,10f,d,0f));
   } else g.setStroke(new BasicStroke(sw));
   g.setFont(p.font());
 }
 public void drawColor(int c){g.setColor(new java.awt.Color(c,true));g.fillRect(0,0,w,h);}
 public void drawRect(float l,float t,float r,float b,Paint p){apply(p);
   Rectangle2D rect=new Rectangle2D.Float(l,t,r-l,b-t);
   if(p.style==Paint.Style.FILL)g.fill(rect);else g.draw(rect);}
 public void drawRect(RectF r,Paint p){drawRect(r.left,r.top,r.right,r.bottom,p);}
 public void drawRoundRect(RectF r,float rx,float ry,Paint p){apply(p);
   RoundRectangle2D rect=new RoundRectangle2D.Float(r.left,r.top,r.width(),r.height(),rx*2,ry*2);
   if(p.style==Paint.Style.FILL)g.fill(rect);else g.draw(rect);}
 public void drawLine(float x1,float y1,float x2,float y2,Paint p){apply(p);g.draw(new Line2D.Float(x1,y1,x2,y2));}
 public void drawText(String t,float x,float y,Paint p){apply(p);
   // Font AWT ukuran bulat; gambar dengan transform skala halus.
   AffineTransform old=g.getTransform();
   float s=Math.max(1f,p.textSize)/Math.max(1,Math.round(p.textSize));
   g.translate(x,y); g.scale(s,s); g.drawString(t,0,0); g.setTransform(old);}
 public int save(){transforms.push(g.getTransform());clips.push(g.getClip());return transforms.size();}
 public void restore(){if(!transforms.isEmpty())g.setTransform(transforms.pop());
   if(!clips.isEmpty())g.setClip(clips.pop());}
 public void scale(float sx,float sy){g.scale(sx,sy);}
 public void clipRect(RectF r){g.clip(new Rectangle2D.Float(r.left,r.top,r.width(),r.height()));}
 public void clipRect(float l,float t,float r,float b){g.clip(new Rectangle2D.Float(l,t,r-l,b-t));}
 public void rotate(float deg,float cx,float cy){g.rotate(Math.toRadians(deg),cx,cy);}
 public Rect getClipBounds(){return new Rect(0,0,w,h);}
}
