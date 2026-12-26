package dev.primordia.core.battle;
import dev.primordia.core.field.*;
public final class Look { public static void main(String[] v) throws Exception {
 Ground g = v.length < 3 ? Ground.level(FieldSize.LARGE) : Ground.of(FieldPlan.of(Fights.place(FieldLand.FOREST, 0.5, false, 0.8, 5)), FieldSize.LARGE); String m=(String)Fights.class.getField(v[0]).get(null);
 Battle b=new Battle(g,FieldSize.LARGE,3); Fights.bring(b,new Fights.Side("a",m,5,.5,true,false),FieldSide.SOUTH);Fights.bring(b,new Fights.Side("b",m,5,.5,true,true),FieldSide.NORTH);b.deploy();b.plan(b.armies.get(0),Plan.valueOf(v[1]));
 BattleSim s=new BattleSim(b,3); while(!b.over()){s.tick(); if(b.now()%100==0){System.out.printf("%4d front %.0f %.0f|",b.now()/20,b.armies.get(0).commander.frontX,b.armies.get(0).commander.frontZ);for(Army a:b.armies){for(Group q:a.groups)if(q.count()>0)System.out.printf(" %s%d@%.0f,%.0f%s n%.0f",q.type.toString().substring(0,4),q.count(),q.x,q.z,a.mob?"":" "+q.job+"/"+q.shape,q.nerve);System.out.print(" ||");}System.out.println();}}
 System.out.println(s.dealt);
}}
