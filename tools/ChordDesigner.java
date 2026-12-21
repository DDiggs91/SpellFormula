// Scratch design search for tuned chords (see docs/handover.md, "How the well-tuned chord boards were found").
// Run from the repo root after mvn compile:
//   mvn -q -pl engine dependency:build-classpath -Dmdep.outputFile=/tmp/cp.txt
//   java -cp engine/target/classes:$(cat /tmp/cp.txt) tools/ChordDesigner.java CEGC <seed> <tries per stage> <beam>
// Example: CEGC 1 30 6 (about 5 minutes). Add chords in the switch in main().
import com.example.spellformula.engine.*; import com.example.spellformula.engine.Formula.*; import java.util.*; import java.util.concurrent.*;
// Beam search: battery line first, then add one path at a time. Every candidate layout is length-tuned by Newton steps on pushes.
public class ChordDesigner {
  static double r(double v){return Math.round(v*1000)/1000.0;}
  static GlyphType[] G; static double[] want; static Physics ph=new Physics();
  record Path(double y,double xo,double f1,double f2,double s1,double s2){}
  record Cfg(double bf,double bs,List<Path> paths,double[] L){}
  record Res(Cfg c,double runner,Report rep){}
  static Formula build(Cfg c){ List<Node> n=new ArrayList<>(); List<Line> l=new ArrayList<>(); double[] L=c.L();
    n.add(Node.glyph("m",G[0],c.bs(),r(c.bf()*L[0]),0)); n.add(Node.output("o",r(L[0]),0)); l.add(new Line(-1,0)); l.add(new Line(0,1));
    for(int p=1;p<=c.paths().size();p++){Path q=c.paths().get(p-1);int i=n.size();double[] xs={0,q.f1(),q.f2(),1};
      for(int k=0;k<4;k++){double x=r(q.xo()+xs[k]*L[p]);n.add(k==0||k==3?Node.joint("p"+p+k,x,q.y()):Node.glyph("p"+p+k,G[p],k==1?q.s1():q.s2(),x,q.y()));}
      l.add(new Line(i,i+1));l.add(new Line(i+1,i+2));l.add(new Line(i+2,i+3));}
    return new Formula("d",null,n,l);}
  static Res tune(Cfg c){ int np=c.paths().size()+1; Report rep=null;
    try{ for(int it=0;it<16;it++){ rep=Simulator.simulate(build(c),ph); double worst=0;
        for(int p=0;p<np;p++){var pc=rep.pieces().get(p); final double w=want[p]; double d=pc.silent()?1e9:pc.cents()-w; worst=Math.max(worst,Math.abs(d));
          final int pp=p; double push=rep.lines().stream().filter(x->x.piece()==pp&&x.pushCents()!=null).mapToDouble(x->x.pushCents()).sum();
          if(Math.abs(d)<300&&push<-50) c.L()[p]*=Math.exp(-d/push);
          else { var near=pc.candidates().stream().min(Comparator.comparingDouble(x->Math.abs(x.cents()-w))); if(near.isPresent()&&Math.abs(near.get().cents()-w)<300) c.L()[p]*=Math.pow(2,(near.get().cents()-w)/1200); }}
        if(worst<0.02){ double run=0; for(var pc:rep.pieces()){var cs=pc.candidates(); run=Math.max(run,cs.size()>1?cs.get(1).strength()/cs.get(0).strength():0);} return new Res(c,run,rep);}
        if(it==6&&worst>300) return null; } }catch(Exception e){} return null; }
  public static void main(String[] a) throws Exception { Random R=new Random(Long.parseLong(a[1])); int tries=Integer.parseInt(a[2]), beam=Integer.parseInt(a[3]);
    switch(a[0]){ case "CEGC"->{G=new GlyphType[]{GlyphType.ALPHA,GlyphType.ETA,GlyphType.PI,GlyphType.ALPHA};want=new double[]{-900,-500,-200,300};}
      case "ACE"->{G=new GlyphType[]{GlyphType.UPSILON,GlyphType.ALPHA,GlyphType.ETA};want=new double[]{0,300,700};}
      case "AA"->{G=new GlyphType[]{GlyphType.UPSILON,GlyphType.UPSILON};want=new double[]{0,1200};} default->throw new IllegalArgumentException();}
    ExecutorService ex=Executors.newFixedThreadPool(4); List<Callable<Res>> jobs=new ArrayList<>();
    double L0=620/Note.hz(want[0]);
    for(int i=0;i<tries;i++){ double bf=0.55+0.2*R.nextDouble(), bs=0.5+3.5*R.nextDouble(); jobs.add(()->tune(new Cfg(bf,bs,List.of(),new double[]{L0}))); }
    List<Res> cur=best(ex.invokeAll(jobs),beam); report(0,cur);
    for(int p=1;p<G.length;p++){ jobs=new ArrayList<>(); final double Lp=1240/Note.hz(want[p]);
      for(Res b:cur) for(int i=0;i<tries;i++){ List<Double> used=new ArrayList<>(List.of(0.0)); for(Path q:b.c().paths()) used.add(q.y());
        double y; do{ y=(R.nextBoolean()?1:-1)*(0.6+2.4*R.nextDouble()); final double yy=y; if(used.stream().allMatch(o->Math.abs(o-yy)>0.45)) break; }while(true);
        Path q=new Path(r(y),-1.5+3*R.nextDouble(),1/6.0+0.1*(R.nextDouble()-0.5),5/6.0+0.1*(R.nextDouble()-0.5),0.5+2.5*R.nextDouble(),0.5+2.5*R.nextDouble());
        List<Path> ps=new ArrayList<>(b.c().paths()); ps.add(q); double[] L=Arrays.copyOf(b.c().L(),p+1); L[p]=Lp;
        Cfg c=new Cfg(b.c().bf(),b.c().bs(),ps,L); jobs.add(()->tune(c)); }
      cur=best(ex.invokeAll(jobs),beam); report(p,cur); if(cur.isEmpty()) break; }
    ex.shutdown(); }
  static List<Res> best(List<Future<Res>> fs,int beam) throws Exception { List<Res> out=new ArrayList<>(); for(var f:fs){Res x=f.get(); if(x!=null) out.add(x);} out.sort(Comparator.comparingDouble(Res::runner)); return out.subList(0,Math.min(beam,out.size())); }
  static void report(int stage,List<Res> rs){ System.out.println("== stage "+stage+": "+rs.size()+" kept"); for(Res x:rs.subList(0,Math.min(3,rs.size()))){ StringBuilder sb=new StringBuilder(String.format("  run %.3f |",x.runner()));
      for(var pc:x.rep().pieces()) sb.append(String.format(" %s%+.3f loud %.2g;",pc.note(),pc.centsOff(),pc.loudness())); System.out.println(sb);
      StringBuilder pth=new StringBuilder("   [\"bat@0,0"); for(Node n:build(x.c()).nodes()){ boolean st=n.kind()==Kind.JOINT&&n.id().endsWith("0"); pth.append(st?"\", \"":" ").append(n.kind()==Kind.OUTPUT?"out":n.kind()==Kind.JOINT?".":n.type().note().label().replace("♯","#")+"*"+r(n.size())).append("@"+n.x()+","+n.y()); }
      System.out.println(pth+"\"]"); } System.out.flush(); }
}
