package dev.tork.dominion.client;

import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** IDK1 transfers key assignments only. A fixed alphabet keeps normal codes short enough for chat. */
final class KeyCode {
    static final String PREFIX="IDK1-";
    private static final int MAX_BYTES=65536, MAX_CODE=16384, MAX_MAPPINGS=1024;
    private KeyCode() {}

    static SortedMap<String,String> resource(String file)throws IOException{
        var map=new TreeMap<String,String>();
        var p=new Properties();
        try(var in=KeyCode.class.getResourceAsStream("/assets/iron_dominion/"+file+".properties")){
            if(in==null)throw new FileNotFoundException(file);
            p.load(in);
        }
        for(var name:p.stringPropertyNames())map.put(name,p.getProperty(name));
        return map;
    }

    private static void validate(String name,String value)throws IOException{
        if(name.isBlank()||name.length()>256||name.chars().anyMatch(Character::isISOControl)
            || value.length()>80 || !value.matches("key\\.(keyboard|mouse)\\.[a-z0-9._]+"))throw new IOException("invalid binding");
    }

    static String encode(Map<String,String> keys)throws IOException {
        if(keys.isEmpty()||keys.size()>MAX_MAPPINGS)throw new IOException("size");
        for(var e:keys.entrySet())validate(e.getKey(),e.getValue());
        var left=new TreeMap<>(keys);
        var bytes=new ByteArrayOutputStream();
        try(var out=new DataOutputStream(bytes)){
            for(var e:resource("keys-v1").entrySet()){
                String value=left.remove(e.getKey());
                if(value==null)out.writeByte(0);
                else if(value.equals(e.getValue()))out.writeByte(1);
                else {out.writeByte(2);out.writeUTF(value);}
            }
            out.writeShort(left.size());
            for(var e:left.entrySet()){
                out.writeUTF(e.getKey());out.writeUTF(e.getValue());
            }
        }
        if(bytes.size()>MAX_BYTES)throw new IOException("too many keys");
        var packed=new ByteArrayOutputStream();
        try(var zip=new GZIPOutputStream(packed)){bytes.writeTo(zip);}
        var code=PREFIX+Base64.getUrlEncoder().withoutPadding().encodeToString(packed.toByteArray());
        if(code.length()>MAX_CODE)throw new IOException("too long");
        return code;
    }

    static SortedMap<String,String> decode(String input)throws IOException{
        if(input==null||input.length()>MAX_CODE+64)throw new IOException("size");
        String code=input.strip();
        if(!code.startsWith(PREFIX)||code.length()>MAX_CODE)throw new IOException("prefix");
        byte[] raw;
        try{
            var payload=code.substring(PREFIX.length());
            var decoded=Base64.getUrlDecoder().decode(payload);
            if(!Base64.getUrlEncoder().withoutPadding().encodeToString(decoded).equals(payload))throw new IOException("damaged code");
            try(var gzip=new GZIPInputStream(new ByteArrayInputStream(decoded))) {
                raw=gzip.readNBytes(MAX_BYTES+1);
            }
        } catch(IllegalArgumentException ex){throw new IOException("bad code",ex);}
        if(raw.length>MAX_BYTES)throw new IOException("size");
        var result=new TreeMap<String,String>();
        var alphabet=resource("keys-v1");
        try(var in=new DataInputStream(new ByteArrayInputStream(raw))){
            for(var e:alphabet.entrySet()){
                int type=in.readUnsignedByte();
                if(type==0)continue;
                if(type>2)throw new IOException("unknown tag");
                String value=type==1?e.getValue():in.readUTF();
                validate(e.getKey(),value);
                result.put(e.getKey(),value);
            }
            int n=in.readUnsignedShort();
            if(n+result.size()>MAX_MAPPINGS)throw new IOException("size");
            for(int i=0;i<n;i++){
                var name=in.readUTF();var value=in.readUTF();
                validate(name,value);
                if(alphabet.containsKey(name)||result.putIfAbsent(name,value)!=null)throw new IOException("duplicate key");
            }
            if(in.read()!=-1||result.isEmpty())throw new IOException("unexpected data");
        }
        return result;
    }
}
