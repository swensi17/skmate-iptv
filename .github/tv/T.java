import okhttp3.*; import java.util.*; import java.util.concurrent.*;
public class T { static OkHttpClient c=new OkHttpClient.Builder().connectTimeout(15,TimeUnit.SECONDS).readTimeout(20,TimeUnit.SECONDS).retryOnConnectionFailure(false).protocols(List.of(Protocol.HTTP_1_1)).build();
 static Request.Builder r(String u){return new Request.Builder().url(u).header("User-Agent","SkMate");}
 public static void main(String[] a) throws Exception { String b="https://github.com/swensi17/skmate-iptv/releases/download/"+a[0]+"/", f=b+"SkMate-IPTV-"+a[0]+"-x86_64.apk";
  if(a.length>1){ String n="https://github.com/swensi17/skmate-iptv/releases.atom"; for(int i=0;i<12;i++) try(Response x=c.newCall(r(n).build()).execute()){ System.out.println("atom "+x.code()+" "+x.header("Retry-After")+" "+x.peekBody(2<<20).string().length()); } }
  for(int i=0;i<3;i++){ try{
   try(Response x=c.newCall(r(b+"SHA256SUMS.txt").build()).execute()){ System.out.println("sums "+x.code()+" "+x.peekBody(2<<20).string().length()); }
   long n; try(Response x=c.newCall(r(f).head().build()).execute()){ System.out.println("head "+x.code()+" len "+x.header("Content-Length")+" enc "+x.header("Content-Encoding")+" "+x.header("Connection")); }
   try(Response x=c.newCall(r(f).build()).execute()){ var in=x.body().byteStream(); byte[] q=new byte[65536]; long s=0; int k; while((k=in.read(q))>=0) s+=k; System.out.println("get "+x.code()+" "+s); }
  }catch(Exception e){ e.printStackTrace(System.out);} } System.exit(0);} }
