package com.parcel.locker;
import java.sql.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.*;

public class Main {
 static Scanner sc=new Scanner(System.in);
 static Map<String,Parcel> parcels=new HashMap<>();
 static Map<String,Compartment> compartments=new HashMap<>();
 static Queue<String> waiting=new ArrayDeque<>();
 static final DateTimeFormatter F=DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
 public static void main(String[] args) {
  try { load(); menu(); }
  catch(Exception e){System.out.println("Startup/database error: "+e.getMessage());}
 }
 static void load() throws SQLException {
  try(Connection c=Database.connect(); Statement s=c.createStatement()){
   ResultSet r=s.executeQuery("SELECT * FROM compartments");
   while(r.next()) compartments.put(r.getString("compartment_id"),
    new Compartment(r.getString("compartment_id"),r.getString("locker_id"),r.getString("size"),r.getString("status")));
   r=s.executeQuery("SELECT * FROM parcels");
   while(r.next()){
    Parcel p=new Parcel(r.getString("parcel_id"),r.getString("recipient"),r.getString("phone"),r.getString("size"),
     r.getTimestamp("arrival_time").toLocalDateTime(),r.getString("status"),r.getString("pickup_code"));
    parcels.put(p.id,p); if(p.status.equals("PENDING")) waiting.offer(p.id);
   }
  }
 }
 static void menu(){
  while(true){
   System.out.println("\\n===== PARCEL LOCKER ASSIGNMENT ENGINE =====");
   System.out.println("1.View compartments  2.Register parcel  3.Allocate parcel");
   System.out.println("4.Collect parcel  5.Occupied report  6.Pending report");
   System.out.println("7.Overdue report  8.Utilization  9.Exit");
   int ch=num("Choice: ");
   try { switch(ch){
    case 1->view(); case 2->register(); case 3->allocate(); case 4->collect();
    case 5->occupied(); case 6->pending(); case 7->overdue(); case 8->utilization();
    case 9->{System.out.println("Goodbye.");return;} default->System.out.println("Invalid choice.");
   }}catch(Exception e){System.out.println("Operation failed: "+e.getMessage());}
  }
 }
 static void view() throws SQLException{
  try(Connection c=Database.connect();Statement s=c.createStatement();ResultSet r=s.executeQuery("SELECT * FROM compartments ORDER BY locker_id")){
   while(r.next())System.out.printf("%s | Locker %s | %s | %s%n",r.getString(1),r.getString(2),r.getString(3),r.getString(4));
  }
 }
 static void register() throws SQLException{
  String id=text("Parcel ID: ").trim();
  if(id.isEmpty()||parcels.containsKey(id)){System.out.println("Empty or duplicate parcel ID.");return;}
  String name=text("Recipient name: "),phone=text("Recipient contact: "),size=size();
  LocalDateTime now=LocalDateTime.now();
  try(Connection c=Database.connect();PreparedStatement p=c.prepareStatement(
   "INSERT INTO parcels(parcel_id,recipient,phone,size,arrival_time,status) VALUES(?,?,?,?,?,'PENDING')")){
   p.setString(1,id);p.setString(2,name);p.setString(3,phone);p.setString(4,size);p.setTimestamp(5,Timestamp.valueOf(now));p.executeUpdate();
  }
  parcels.put(id,new Parcel(id,name,phone,size,now,"PENDING",null));waiting.offer(id);
  System.out.println("Parcel registered and added to waiting queue.");
 }
 static synchronized void allocate() throws SQLException{
  String id=waiting.poll(); if(id==null){System.out.println("No pending parcel.");return;}
  Parcel p=parcels.get(id); if(p==null||!p.status.equals("PENDING"))return;
  String cid=compartments.values().stream().filter(x->x.status.equals("AVAILABLE")&&rank(x.size)>=rank(p.size))
   .min(Comparator.comparingInt(x->rank(x.size))).map(x->x.id).orElse(null);
  if(cid==null){waiting.offer(id);System.out.println("No suitable compartment. Parcel remains pending.");return;}
  String code=String.format("%06d",new Random().nextInt(1000000));
  try(Connection c=Database.connect()){
   c.setAutoCommit(false);
   try(PreparedStatement lock=c.prepareStatement("SELECT status FROM compartments WHERE compartment_id=? FOR UPDATE")){
    lock.setString(1,cid);try(ResultSet r=lock.executeQuery()){if(!r.next()||!r.getString(1).equals("AVAILABLE")){c.rollback();waiting.offer(id);return;}}
   }
   try(PreparedStatement a=c.prepareStatement("INSERT INTO assignments(parcel_id,compartment_id,assigned_at) VALUES(?,?,?)")){
    a.setString(1,id);a.setString(2,cid);a.setTimestamp(3,Timestamp.valueOf(LocalDateTime.now()));a.executeUpdate();}
   try(PreparedStatement u=c.prepareStatement("UPDATE compartments SET status='OCCUPIED' WHERE compartment_id=?")){
    u.setString(1,cid);u.executeUpdate();}
   try(PreparedStatement u=c.prepareStatement("UPDATE parcels SET status='ASSIGNED',pickup_code=? WHERE parcel_id=?")){
    u.setString(1,code);u.setString(2,id);u.executeUpdate();}
   c.commit();
  }catch(SQLException e){waiting.offer(id);throw e;}
  p.status="ASSIGNED";p.code=code;compartments.get(cid).status="OCCUPIED";
  System.out.println("Assigned to "+cid+". Pickup code: "+code);
 }
 static synchronized void collect() throws SQLException{
  String id=text("Parcel ID: "),code=text("Pickup code: ");Parcel p=parcels.get(id);
  if(p==null||!p.status.equals("ASSIGNED")||p.code==null||!p.code.equals(code)){System.out.println("Invalid ID/code.");return;}
  try(Connection c=Database.connect()){
   c.setAutoCommit(false);String cid=null;
   try(PreparedStatement q=c.prepareStatement("SELECT compartment_id FROM assignments WHERE parcel_id=? AND collected_at IS NULL FOR UPDATE")){
    q.setString(1,id);try(ResultSet r=q.executeQuery()){if(r.next())cid=r.getString(1);}}
   if(cid==null){c.rollback();System.out.println("No active assignment.");return;}
   try(PreparedStatement u=c.prepareStatement("UPDATE assignments SET collected_at=? WHERE parcel_id=? AND collected_at IS NULL")){
    u.setTimestamp(1,Timestamp.valueOf(LocalDateTime.now()));u.setString(2,id);u.executeUpdate();}
   try(PreparedStatement u=c.prepareStatement("UPDATE compartments SET status='AVAILABLE' WHERE compartment_id=?")){
    u.setString(1,cid);u.executeUpdate();}
   try(PreparedStatement u=c.prepareStatement("UPDATE parcels SET status='COLLECTED',pickup_code=NULL WHERE parcel_id=?")){
    u.setString(1,id);u.executeUpdate();} c.commit();
   compartments.get(cid).status="AVAILABLE";p.status="COLLECTED";p.code=null;
   System.out.println("Collected successfully. "+cid+" is available.");
  }
 }
 static void occupied(){compartments.values().stream().filter(x->x.status.equals("OCCUPIED")).forEach(x->System.out.println(x.id+" "+x.size));}
 static void pending(){parcels.values().stream().filter(x->x.status.equals("ASSIGNED")).forEach(x->System.out.println(x.id+" "+x.recipient));}
 static void overdue(){
  LocalDateTime limit=LocalDateTime.now().minusHours(48);
  List<Parcel> list=parcels.values().stream().filter(x->x.status.equals("ASSIGNED")&&x.arrival.isBefore(limit)).sorted(Comparator.comparing(x->x.arrival)).collect(Collectors.toList());
  System.out.println("Overdue (48-hour rule):");list.forEach(x->System.out.println(x.id+" "+x.recipient));
  if(list.isEmpty())System.out.println("No overdue parcels.");
 }
 static void utilization(){long total=compartments.size(),used=compartments.values().stream().filter(x->x.status.equals("OCCUPIED")).count();
  System.out.printf("Utilization: %d/%d = %.2f%%%n",used,total,total==0?0:used*100.0/total);}
 static String size(){while(true){String s=text("Size SMALL/MEDIUM/LARGE: ").toUpperCase();if(List.of("SMALL","MEDIUM","LARGE").contains(s))return s;System.out.println("Invalid size.");}}
 static int rank(String s){return switch(s){case "SMALL"->1;case "MEDIUM"->2;case "LARGE"->3;default->0;};}
 static String text(String q){System.out.print(q);return sc.nextLine().trim();}
 static int num(String q){try{return Integer.parseInt(text(q));}catch(Exception e){return -1;}}
 static class Parcel{
  String id,recipient,phone,size,status,code;LocalDateTime arrival;
  Parcel(String i,String n,String ph,String s,LocalDateTime a,String st,String co){id=i;recipient=n;phone=ph;size=s;arrival=a;status=st;code=co;}
 }
 static class Compartment{
  String id,locker,size,status;
  Compartment(String i,String l,String s,String st){id=i;locker=l;size=s;status=st;}
 }
}
