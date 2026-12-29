package dev.tork.dominion.client;

import java.net.*;
import java.util.*;

/** Home LAN addresses only. No external address lookup, port forwarding or network probing. */
record LanAddress(String ip, String label, int rank) {
    String address(int port){return ip+":"+port;}
    static boolean privateV4(String address){
        if(address==null || !address.matches("(?:[0-9]{1,3}\\.){3}[0-9]{1,3}"))return false;
        String[] parts=address.split("\\.");
        for(String part:parts)if(part.length()>1 && part.charAt(0)=='0' || Integer.parseInt(part)>255)return false;
        int a=Integer.parseInt(parts[0]),b=Integer.parseInt(parts[1]);
        return a==10 || a==192 && b==168 || a==172 && b>=16 && b<32;
    }
    static String parse(String raw){
        if(raw==null||raw.length()>64)return "";
        String str=raw.strip();
        int i=str.indexOf(':');
        if(i<1||!privateV4(str.substring(0,i)))return "";
        String port=str.substring(i+1);
        if(!port.matches("[1-9][0-9]{0,4}")||Integer.parseInt(port)>65535)return "";
        return str;
    }
    static List<LanAddress> adapters(){
        var result=new ArrayList<LanAddress>();
        try {
            for(var adapter:Collections.list(NetworkInterface.getNetworkInterfaces())){
                if(!adapter.isUp() || adapter.isLoopback() || adapter.isPointToPoint())continue;
                String name=Objects.toString(adapter.getDisplayName(),adapter.getName());
                String label=(name+" "+adapter.getName()).toLowerCase(Locale.ROOT);
                int rank=label.matches(".*(virtual|vpn|tunnel|tap-|wireguard|tailscale|wsl|hyper-v|zerotier|docker|radmin|hamachi).*") || adapter.isVirtual()?3:
                    label.matches(".*(wi-fi|wifi|wireless|wlan|802\\.11|беспровод).*")?0:1;
                for(var addr:Collections.list(adapter.getInetAddresses())){
                    if(addr instanceof Inet4Address && privateV4(addr.getHostAddress()))
                        result.add(new LanAddress(addr.getHostAddress(),name,rank));
                }
            }
        }catch(SocketException|SecurityException ignored){}
        result.sort(Comparator.comparingInt(LanAddress::rank).thenComparing(LanAddress::ip));
        return List.copyOf(result);
    }
}
