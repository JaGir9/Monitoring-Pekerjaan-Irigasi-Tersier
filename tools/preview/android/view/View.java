package android.view;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
public class View{
 private final Context context; private int width,height;
 public View(Context c){context=c;}
 public Resources getResources(){return context.getResources();}
 public void setBackgroundColor(int c){}
 public void requestLayout(){} public void invalidate(){}
 public boolean performClick(){return true;}
 public int getWidth(){return width;} public int getHeight(){return height;}
 protected void setMeasuredDimension(int w,int h){width=w;height=h;}
 protected void onMeasure(int w,int h){}
 protected void onDraw(Canvas c){}
 public boolean onTouchEvent(MotionEvent e){return false;}
}
