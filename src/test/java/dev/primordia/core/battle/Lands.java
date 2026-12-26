package dev.primordia.core.battle;
import dev.primordia.core.field.*; import java.util.*; import java.util.stream.*;
public final class Lands { public static void main(String[] v) {
 FieldPlace[] ps = {Fights.place(FieldLand.MEADOW, 0.4, false, 0.4, 11), Fights.place(FieldLand.MEADOW, 0.3, true, 0.3, 21), Fights.place(FieldLand.SNOW, 0.6, false, 0.2, 3), Fights.place(FieldLand.FOREST, 0.5, false, 0.8, 5), Fights.place(FieldLand.SWAMP, 0.2, true, 0.4, 8), Fights.place(FieldLand.DESERT, 0.5, false, 0, 13), Fights.place(FieldLand.SAVANNA, 0.2, false, 0.1, 14)};
 String[] ms={Fights.MIXED,Fights.RIDERS,Fights.SHOTS,Fights.WALL};
 List<Ground> gs=Arrays.stream(ps).parallel().map(p->Ground.of(FieldPlan.of(p),FieldSize.LARGE)).toList();
 for(Plan p:Plan.values()) if(p!=Plan.LEAVE_TOGETHER){ int[][] w=new int[4][7]; int n=3;
  IntStream.range(0,4*7*n).parallel().forEach(i->{int m=i%4,g=i/4%7; Battle b=new Battle(gs.get(g),FieldSize.LARGE,i);
   Fights.bring(b,new Fights.Side("a",ms[m],5,.5,true,false),FieldSide.SOUTH);Fights.bring(b,new Fights.Side("b",ms[m],5,.5,true,true),FieldSide.NORTH);b.deploy();b.plan(b.armies.get(0),p);
   BattleSim s=new BattleSim(b,i);while(!b.over())s.tick(); if(b.won()!=null&&b.won().id==0)synchronized(w){w[m][g]++;}});
  System.out.printf("%-17s",p); for(int m=0;m<4;m++){System.out.print("  "+"MRSW".charAt(m)+" "+Arrays.toString(w[m]).replace(" ",""));} System.out.println(); }
}}
