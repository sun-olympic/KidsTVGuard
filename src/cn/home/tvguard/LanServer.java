package cn.home.tvguard;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import static java.nio.charset.StandardCharsets.*;

/** One listener for the browser origin. A prompt and the bound controller have separate lifetimes. */
final class LanServer {
    interface Name {
        String host(boolean wait);
        void close();
    }
    interface Publisher { Name open(Inet4Address address); }
    static volatile Publisher publisher;
    private final Name name;
    String alias(boolean wait){
        String value=name==null?null:name.host(wait);
        return value==null?null:value+":"+PhoneServer.PORT;
    }
    private static LanServer shared;
    private final Inet4Address address;
    private final int prefix;
    private final ServerSocket listener;
    final String host;
    final boolean fixed;
    private volatile boolean closed;
    private volatile PhoneServer prompt;
    private volatile RemoteControl control;
    private final ThreadPoolExecutor clients=new ThreadPoolExecutor(0,4,8,TimeUnit.SECONDS,
            new SynchronousQueue<Runnable>());
    private final Set<Socket> sockets=Collections.newSetFromMap(new ConcurrentHashMap<Socket,Boolean>());

    private LanServer(Inet4Address ip,int bits,boolean fallback)throws IOException{
        address=ip;prefix=bits;
        ServerSocket socket=new ServerSocket();
        try{
            socket.setReuseAddress(true);
            socket.bind(new InetSocketAddress(ip,PhoneServer.PORT),8);
        }catch(IOException err){
            socket.close();
            if(!fallback || !(err instanceof BindException))throw err;
            socket=new ServerSocket(0,8,ip);
        }
        listener=socket;
        fixed=listener.getLocalPort()==PhoneServer.PORT;
        host=ip.getHostAddress()+":"+listener.getLocalPort();
        Publisher factory=publisher;
        name=fixed && factory!=null?factory.open(ip):null;
        new Thread(this::serve,"TVLock-LAN").start();
    }

    private static LanServer get(Inet4Address ip,int prefix,boolean fallback)throws IOException{
        if(shared!=null && (!shared.address.equals(ip) || shared.prefix!=prefix || shared.closed))
            shared.shutdown();
        if(shared==null)shared=new LanServer(ip,prefix,fallback);
        return shared;
    }
    static synchronized LanServer attach(Inet4Address ip,int prefix,PhoneServer prompt)throws IOException{
        LanServer lan=get(ip,prefix,true);
        if(lan.prompt!=null && lan.prompt.active())throw new IOException("prompt busy");
        lan.prompt=prompt;
        return lan;
    }
    static synchronized void provide(Inet4Address ip,int prefix,RemoteControl controller)throws IOException{
        LanServer lan=get(ip,prefix,false);
        if(lan.fixed)lan.control=controller;
    }
    static synchronized void remove(RemoteControl controller){
        if(shared==null || shared.control!=controller)return;
        shared.control=null;
        if(shared.prompt==null)shared.shutdown();
    }
    static synchronized void detach(PhoneServer prompt){
        if(shared==null || shared.prompt!=prompt)return;
        shared.prompt=null;
        if(shared.control==null)shared.shutdown();
    }
    boolean live(){return !closed;}
    private void shutdown(){
        synchronized(LanServer.class){
            if(closed)return;
            closed=true;
            if(shared==this)shared=null;
            if(name!=null)name.close();
            try{listener.close();}catch(IOException ignored){}
            for(Socket s:sockets)try{s.close();}catch(IOException ignored){}
            clients.shutdownNow();
        }
    }
    static InterfaceAddress home()throws IOException{
        Enumeration<NetworkInterface> interfaces=NetworkInterface.getNetworkInterfaces();
        while(interfaces!=null && interfaces.hasMoreElements()){
            NetworkInterface nic=interfaces.nextElement();
            if(!nic.getName().matches("(wlan|eth)[0-9]+") || !nic.isUp())continue;
            for(InterfaceAddress entry:nic.getInterfaceAddresses()){
                InetAddress addr=entry.getAddress();
                int prefix=entry.getNetworkPrefixLength();
                if(addr instanceof Inet4Address && addr.isSiteLocalAddress() && prefix>=8 && prefix<32)return entry;
            }
        }
        throw new IOException("no LAN");
    }
    private void serve(){
        try{
            while(!closed){
                Socket s=listener.accept();
                if(closed || !PhoneServer.sameLan(address,s.getInetAddress(),prefix)){s.close();continue;}
                sockets.add(s);
                try{clients.execute(()->handle(s));}
                catch(RejectedExecutionException e){sockets.remove(s);s.close();}
            }
        }catch(IOException ignored){}finally{shutdown();}
    }
    private static String line(InputStream in)throws IOException{
        StringBuilder b=new StringBuilder();
        while(b.length()<2048){
            int c=in.read();
            if(c<0)throw new EOFException();
            if(c==10)return b.toString();
            if(c!=13)b.append((char)c);
        }
        throw new IOException("header");
    }
    private static void reply(Socket s,int status,String type,byte[] bytes)throws IOException {
        String headers="HTTP/1.1 "+status+(status==200?" OK":" Rejected")+"\r\n"+
            "Content-Type: "+type+"\r\nContent-Length: "+bytes.length+"\r\nConnection: close\r\n"+
            "Cache-Control: no-store\r\nReferrer-Policy: same-origin\r\nX-Content-Type-Options: nosniff\r\n"+
            "X-Frame-Options: DENY\r\nContent-Security-Policy: default-src 'none'; script-src 'self'; "+
            "style-src 'self' 'unsafe-inline'; connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'\r\n\r\n";
        OutputStream out=s.getOutputStream();
        out.write(headers.getBytes(US_ASCII));out.write(bytes);out.flush();
    }

    private void handle(Socket socket){
        PhoneServer done=null;
        try(Socket s=socket){
            s.setSoTimeout(4000);
            InputStream in=new BufferedInputStream(s.getInputStream());
            String request=line(in);
            Map<String,String> headers=new HashMap<>();
            int total=0;
            while(true){
                String h=line(in);if(h.isEmpty())break;
                total+=h.length();
                int sep=h.indexOf(':');
                if(total>12288 || sep<1)return;
                if(headers.put(h.substring(0,sep).toLowerCase(Locale.ROOT),h.substring(sep+1).trim())!=null)return;
            }
            String authority=headers.get("host");
            if(closed || authority==null || headers.containsKey("transfer-encoding"))return;
            if(!host.equals(authority) && !authority.equals(alias(false)))return;
            PhoneServer p=prompt;
            RemoteControl c=control;
            if(p!=null && p.active() && request.matches("GET /[0-9]{8} HTTP/1\\.1")){
                String target=p.manualLink(request.substring(5,13),authority);
                if(target!=null){
                    String redirect="HTTP/1.1 302 Found\r\nLocation: "+target+"\r\nCache-Control: no-store\r\n"+
                        "Referrer-Policy: no-referrer\r\nContent-Length: 0\r\nConnection: close\r\n\r\n";
                    s.getOutputStream().write(redirect.getBytes(US_ASCII));
                    return;
                }
            }
            if(p!=null && p.active() && request.equals("GET "+p.path+" HTTP/1.1")){
                reply(s,200,"text/html; charset=utf-8",p.page);return;
            }
            if(request.equals("GET /forge.min.js HTTP/1.1") || request.equals("GET /phone.js HTTP/1.1")){
                byte[] script=null;
                String file=request.split(" ")[1].substring(1);
                if(p!=null && p.active())script=p.handler.asset(file);
                else if(c!=null && file.equals("forge.min.js"))script=c.host.asset(file);
                if(script!=null){reply(s,200,"application/javascript",script);return;}
            }
            if(c!=null){
                if(request.equals("GET / HTTP/1.1") || request.equals("GET /control HTTP/1.1")){
                    String fixedHost=alias(false);
                    String stable=fixedHost==null || fixedHost.equals(authority)?"":"http://"+fixedHost+"/control";
                    String html=new String(c.host.asset("control.html"),UTF_8).replace("@@STABLE@@",stable);
                    reply(s,200,"text/html; charset=utf-8",html.getBytes(UTF_8));return;
                }
                if(request.equals("GET /control.js HTTP/1.1")){
                    reply(s,200,"application/javascript",c.host.asset("control.js"));return;
                }
                if(request.equals("GET /challenge HTTP/1.1")){
                    reply(s,200,"text/plain",c.challenge().getBytes(US_ASCII));return;
                }
            }
            if(("http://"+authority).equals(headers.get("origin")) &&
                    "application/octet-stream".equals(headers.get("content-type"))){
                String size=headers.get("content-length");
                if(request.equals("POST /authorize HTTP/1.1") && p!=null && p.active() && "256".equals(size)){
                    byte[] packet=new byte[256];
                    new DataInputStream(in).readFully(packet);
                    String result=p.authorize(packet);
                    if("ok".equals(result))done=p;
                    reply(s,200,"text/plain",result.getBytes(US_ASCII));return;
                }
                if(request.equals("POST /control HTTP/1.1") && c!=null && size!=null && size.matches("[1-9][0-9]{1,2}")){
                    int length=Integer.parseInt(size);
                    if(length>=64 && length<=200){
                        byte[] packet=new byte[length];
                        new DataInputStream(in).readFully(packet);
                        byte[] response=c.handle(packet);
                        if(response!=null){reply(s,200,"application/octet-stream",response);return;}
                    }
                }
            }
            reply(s,403,"text/plain",new byte[0]);
        }catch(IOException ignored){
            // Mobile browsers may disconnect or abandon speculative connections.
        }finally{
            sockets.remove(socket);
            if(done!=null){done.close();done.handler.accepted(done);}
        }
    }
}
