package me.svepisode.floatdm;
public class OnlineTest {
 public static void main(String[] args)throws Exception{
  for(long cid:new long[]{1473592724L,49053680L}){
   java.util.List<DanmuParser.Entry> data=Online.get(cid);
   System.out.println("CID "+cid+" count "+data.size());
   if(data.isEmpty())throw new AssertionError();
  }
 }
}
