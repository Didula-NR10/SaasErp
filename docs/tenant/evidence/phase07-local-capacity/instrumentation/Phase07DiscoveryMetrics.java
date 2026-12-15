package com.saaserp.erp.shared.tenant.infrastructure.credential;
import java.sql.*;import java.util.*;import java.util.concurrent.*;import java.util.concurrent.atomic.*;import java.lang.reflect.*;import javax.sql.DataSource;
/** Disposable observation only; never packaged in the application. */
public final class Phase07DiscoveryMetrics {
 static volatile long begin=Long.MAX_VALUE,end=0;
 static final Map<String,Histogram> times=new ConcurrentHashMap<>();
 static final Map<String,LongAdder> events=new ConcurrentHashMap<>();
 static final Map<Connection,Long> held=new ConcurrentHashMap<>();
 static final class Histogram {final LongAdder count=new LongAdder(),sum=new LongAdder();final AtomicLongArray bins=new AtomicLongArray(4001);void add(long ns){count.increment();sum.add(ns);bins.incrementAndGet((int)Math.min(4000,Math.max(0,ns/1000000)));}long p95(){long target=(long)Math.ceil(count.sum()*.95),seen=0;for(int i=0;i<bins.length();i++){seen+=bins.get(i);if(seen>=target)return i+1;}return 4001;}}
 public static void window(long from,long to){begin=from;end=to;}
 public static void time(String name,long start){if(start>=begin&&start<end)times.computeIfAbsent(name,k->new Histogram()).add(System.nanoTime()-start);}
 public static void event(String name){long now=System.nanoTime();if(now>=begin&&now<end)events.computeIfAbsent(name,k->new LongAdder()).increment();}
 public static void sql(Throwable error){if(error instanceof SQLException e){String state=e.getSQLState();event("sqlstate_"+(state!=null&&state.matches("[A-Z0-9]{5}")?state:"unavailable"));}}
 public static Connection checkout(DataSource source,String label)throws SQLException{
  long start=System.nanoTime();Connection c=source.getConnection();time(label+"_wait",start);long acquired=System.nanoTime();AtomicBoolean closed=new AtomicBoolean();
  return (Connection)Proxy.newProxyInstance(Connection.class.getClassLoader(),new Class<?>[]{Connection.class},(proxy,method,args)->{
   if(method.getName().equals("toString"))return "DiscoveryControl[REDACTED]";
   try{return method.invoke(c,args);}catch(InvocationTargetException failure){throw failure.getCause();}
   finally{if(method.getName().equals("close")&&closed.compareAndSet(false,true))time(label+"_hold",acquired);}
  });
 }
 public static void acquired(Connection c){held.put(c,System.nanoTime());}
 public static void returned(Connection c){Long start=held.remove(c);if(start!=null)time("physical_hold",start);}
 public static String report(){StringBuilder out=new StringBuilder();new TreeMap<>(times).forEach((k,v)->out.append(k).append("_count=").append(v.count.sum()).append('\n').append(k).append("_mean_ms=").append(v.sum.sum()/1e6/Math.max(1,v.count.sum())).append('\n').append(k).append("_p95_ms_upper=").append(v.p95()).append('\n'));new TreeMap<>(events).forEach((k,v)->out.append(k).append('=').append(v.sum()).append('\n'));return out.toString();}
}
