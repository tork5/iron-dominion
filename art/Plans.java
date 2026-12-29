import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Original 32px item art. Thin plan lines, folded paper edges and a pictogram for each job. */
class Plans {
 static Graphics2D g;
 static final int PAPER=0xe6fcfa,BRASS=0xffcd6f,SHADOW=0x10243b,DARK=0x163b59,LINE=0x2c627d;
 static void pen(int ink){g.setColor(new Color(ink));}
 static void bar(int x,int y,int w,int h,int ink){pen(ink);g.fillRect(x,y,w,h);}
 static void box(int x,int y,int w,int h){g.drawRect(x,y,w,h);}
 static void line(int...xy){for(int i=2;i<xy.length;i+=2)g.drawLine(xy[i-2],xy[i-1],xy[i],xy[i+1]);}
 static void circle(int x,int y,int r){g.drawOval(x-r,y-r,2*r,2*r);}
 static void ring(int x,int y,int r){g.fillOval(x-r,y-r,2*r+1,2*r+1);}
 static void icon(String k){
    pen(PAPER);g.setStroke(new BasicStroke(1.7f,BasicStroke.CAP_SQUARE,BasicStroke.JOIN_MITER));
    switch(k) {
     case "hall"->{line(8,12,16,7,24,12,8,12);for(int x=10;x<=22;x+=4)line(x,14,x,21);line(8,22,24,22);bar(15,9,3,2,BRASS);}
     case "home"->{line(8,15,16,8,24,15);box(11,14,10,8);bar(15,17,3,5,BRASS);bar(19,8,2,3,PAPER);}
     case "builder"->{line(10,21,19,12);line(10,20,19,11);line(12,9,17,8,22,13,19,16,13,10);bar(8,20,4,3,BRASS);}
     case "mill"->{line(9,22,17,8,22,8,19,13,24,16,20,20,13,15);bar(9,19,4,3,BRASS);}
     case "mine"->{line(9,22,22,8);line(12,8,17,8,23,14,23,19);bar(14,15,3,3,BRASS);}
     case "farm"->{line(8,15,12,9,19,9,23,15);line(10,15,10,22,22,22,22,15);pen(BRASS);line(16,21,16,12);line(13,15,16,17,19,15);}
     case "field"->{line(16,23,16,8);for(int y=19;y>10;y-=4){line(11,y-3,16,y,21,y-3);}bar(15,7,3,4,BRASS);}
     case "barracks"->{line(8,8,12,9,22,21);line(24,8,20,9,10,21);pen(BRASS);line(8,16,14,22);line(18,22,24,16);}
     case "store"->{box(9,10,14,12);line(9,10,23,22);line(9,22,23,10);bar(11,7,11,2,BRASS);}
     case "tower"->{line(9,7,9,13,12,15,11,22,21,22,20,15,23,13,23,7);line(9,11,23,11);bar(14,7,4,5,PAPER);bar(15,16,3,6,BRASS);}
     case "wall"->{box(9,11,14,11);line(9,16,23,16);line(16,12,16,16);for(int x=9;x<=21;x+=6)bar(x,8,3,3,BRASS);line(13,17,13,22);line(19,17,19,22);}
     case "gate"->{line(9,22,9,13,14,8,18,8,23,13,23,22);pen(BRASS);line(10,16,22,16);for(int x=13;x<22;x+=3)line(x,13,x,20);}
     case "lab"->{line(12,8,20,8);line(14,9,14,14,9,21,23,21,18,14,18,9);bar(13,17,7,3,BRASS);bar(16,11,2,2,PAPER);}
     case "clinic"->{bar(13,8,6,15,PAPER);bar(8,13,16,5,PAPER);bar(14,14,4,3,0xff7963);}
     case "market"->{box(10,15,12,7);line(8,14,11,8,21,8,24,14,8,14);for(int x=12;x<22;x+=5)bar(x,9,2,5,BRASS);bar(10,19,12,2,BRASS);}
     case "smith"->{line(8,11,23,11,23,15,19,15,16,19,20,22,11,22,14,18,12,15,8,11);bar(18,7,3,2,BRASS);}
     case "power"->{line(18,7,10,16,16,16,14,23,23,12,16,12,18,7);bar(15,13,4,3,BRASS);}
     case "armory"->{line(10,9,22,9,22,16,16,22,10,16,10,9);pen(BRASS);line(13,13,19,13);line(16,11,16,17);}
     case "refinery"->{line(16,7,10,16,10,19,14,22,18,22,22,19,22,16,16,7);pen(BRASS);line(14,15,13,18,15,19);}
     case "garage"->{box(9,16,14,5);box(12,11,7,5);line(18,11,24,8);bar(11,18,10,2,BRASS);}
     case "helipad"->{circle(16,15,8);pen(BRASS);line(13,11,13,19);line(19,11,19,19);line(13,15,19,15);}
     case "radar"->{circle(16,15,7);line(16,15,24,8);pen(BRASS);ring(13,17,1);ring(19,13,1);}
     case "school"->{line(8,13,16,9,24,13,16,17,8,13);line(12,16,12,19,16,21,20,19,20,16);pen(BRASS);line(23,14,23,19);}
     case "canteen"->{line(8,16,24,16,20,22,12,22,8,16);pen(BRASS);for(int x=12;x<=20;x+=4)line(x,13,x-1,11,x,8);}
     case "workshop"->{circle(16,15,6);for(int i=0;i<8;i++){double a=i*Math.PI/4;bar(15+(int)(7*Math.cos(a)),14+(int)(7*Math.sin(a)),3,3,PAPER);}pen(BRASS);circle(16,15,2);}
     case "library"->{line(9,9,16,12,23,9,23,20,16,22,9,20,9,9);pen(BRASS);line(16,12,16,22);}
     case "staff"->{circle(16,15,7);line(16,7,16,22);line(8,15,24,15);pen(BRASS);line(13,18,19,12,16,17,13,18);}
     case "yard"->{circle(16,15,7);circle(16,15,4);pen(BRASS);ring(16,15,2);}
     case "greenhouse"->{line(16,22,16,14,10,10,9,14,16,18);pen(BRASS);line(16,15,19,9,23,9,22,13,16,15);}
     default->throw new IllegalArgumentException(k);
    }
 }
 public static void main(String[] args)throws Exception{
    for(String k:args){
        var img=new BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB);
        g=img.createGraphics();
        bar(3,3,26,26,SHADOW);bar(4,4,24,24,DARK);
        for(int i=6;i<28;i+=4){bar(5,i,22,1,LINE);bar(i,5,1,22,LINE);}
        bar(2,2,28,5,SHADOW);bar(3,3,26,3,0x88c8d9);bar(4,3,23,1,PAPER);
        bar(2,25,28,5,SHADOW);bar(3,26,26,3,0x81b9ca);bar(4,26,23,1,PAPER);
        bar(4,28,23,1,0x467c9a);bar(25,24,3,6,0xc37636);bar(25,25,2,4,BRASS);
        bar(6,23,4,1,0x6da6bc);bar(6,7,1,3,0x6da6bc);
        icon(k);g.dispose();
        ImageIO.write(img,"png",new File("src/main/resources/assets/iron_dominion/textures/item/plan_"+k+".png"));
    }
 }
}
