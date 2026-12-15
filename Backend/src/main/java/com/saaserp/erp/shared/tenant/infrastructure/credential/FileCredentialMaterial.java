package com.saaserp.erp.shared.tenant.infrastructure.credential;

import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.*;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import com.saaserp.erp.shared.tenant.application.credential.CredentialBinding;

/** Operator-mounted, purpose/database-bound versioned AES material; no generated key or fallback. */
public final class FileCredentialMaterial implements JdbcCredentialKeys.Material {
    private final String active;
    private final Map<String,SecretKey> keys;
    public FileCredentialMaterial(Path file,String database,CredentialBinding.Purpose purpose) {
        try {
            var properties=new HashMap<>(readPrivateProperties(file));
            if(!database.equals(properties.remove("database"))||!purpose.name().equals(properties.remove("purpose")))throw new IllegalStateException();
            active=properties.remove("active");if(active==null||!active.matches("[A-Za-z0-9_-]{1,64}")||properties.isEmpty()||properties.size()>16)throw new IllegalStateException();
            var loaded=new HashMap<String,SecretKey>();
            for(var item:properties.entrySet()){
                if(!item.getKey().matches("key\\.[A-Za-z0-9_-]{1,64}"))throw new IllegalStateException();
                byte[] value=Base64.getDecoder().decode(item.getValue());
                try{if(value.length!=32)throw new IllegalStateException();loaded.put(item.getKey().substring(4),new SecretKeySpec(value,"AES"));}finally{Arrays.fill(value,(byte)0);}
            }
            if(!loaded.containsKey(active))throw new IllegalStateException();keys=Map.copyOf(loaded);
        }catch(Exception unavailable){throw new IllegalStateException("Private purpose-scoped credential material unavailable");}
    }
    public static void requirePrivate(Path file,boolean directory)throws Exception{
        if(file==null||Files.isSymbolicLink(file)||!(directory?Files.isDirectory(file,LinkOption.NOFOLLOW_LINKS):Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS))
            ||((Number)Files.getAttribute(file,"unix:uid",LinkOption.NOFOLLOW_LINKS)).longValue()!=effectiveUid()
            ||!Files.getPosixFilePermissions(file,LinkOption.NOFOLLOW_LINKS).equals(PosixFilePermissions.fromString(directory?"rwx------":"rw-------")))throw new IllegalStateException();
    }
    public static long effectiveUid()throws Exception {
        String line=Files.readAllLines(Path.of("/proc/self/status")).stream().filter(value -> value.startsWith("Uid:")).findFirst().orElseThrow();
        return Long.parseLong(line.strip().split("\\s+")[4]);
    }
    public static void requireExecutionUid(long expected)throws Exception {
        String[] fields=Files.readAllLines(Path.of("/proc/self/status")).stream().filter(value -> value.startsWith("Uid:")).findFirst().orElseThrow().strip().split("\\s+");
        for(int i=1;i<=4;i++)if(Long.parseLong(fields[i])!=expected)throw new IllegalStateException("Dedicated execution identity required");
    }
    public static Map<String,String> readPrivateProperties(Path file)throws Exception {
        requirePrivate(file,false);requirePrivate(file.getParent(),true);
        if(Files.size(file)>65536)throw new IllegalStateException();
        var values=new HashMap<String,String>();
        for(String line:Files.readAllLines(file,java.nio.charset.StandardCharsets.UTF_8)){
            line=line.strip();if(line.isEmpty()||line.startsWith("#"))continue;
            int equal=line.indexOf('=');
            if(equal<1||!line.substring(0,equal).matches("[A-Za-z][A-Za-z0-9_.-]{0,127}")||values.putIfAbsent(line.substring(0,equal),line.substring(equal+1))!=null)throw new IllegalStateException();
        }
        return Map.copyOf(values);
    }
    @Override public String activeVersion(){return active;}
    @Override public SecretKey resolve(String version){SecretKey key=keys.get(version);if(key==null)throw new IllegalStateException("Credential key version unavailable");return key;}
    public boolean sharesMaterial(FileCredentialMaterial other){
        for(var a:keys.values())for(var b:other.keys.values()){
            byte[] left=a.getEncoded(),right=b.getEncoded();try{if(Arrays.equals(left,right))return true;}finally{Arrays.fill(left,(byte)0);Arrays.fill(right,(byte)0);}
        }
        return false;
    }
    @Override public String toString(){return "FileCredentialMaterial[REDACTED]";}
}
