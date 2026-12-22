package com.saaserp.erp.shared.tenant.infrastructure.credential;

import java.nio.file.*;
import java.nio.channels.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.*;

/** Owner-private metadata only: no claim tokens, passwords, verifier, keys or SQL parameters. */
final class NativeAcceptanceJournal implements AutoCloseable {
    static final String PROTOCOL="phase08-native-stabilized-v1";
    private final Path path=Path.of("target/phase08-native/run.properties");
    private final Properties data=new Properties();
    private final FileChannel channel;
    private final FileLock lock;
    NativeAcceptanceJournal(boolean recovery)throws Exception {
        Files.createDirectories(path.getParent());
        Path guard=path.resolveSibling("run.lock");
        if(Files.exists(guard))TenantCredentialDatabaseFixture.requirePrivate(guard,false);
        channel=FileChannel.open(guard,Set.of(StandardOpenOption.CREATE,StandardOpenOption.WRITE),PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        FileLock acquired;try{acquired=channel.tryLock();}catch(Exception failure){channel.close();throw failure;}if(acquired==null){channel.close();throw new IllegalStateException("Native acceptance already running");}lock=acquired;
        try {
            if(Files.exists(path)){TenantCredentialDatabaseFixture.requirePrivate(path,false);try(var in=Files.newInputStream(path)){data.load(in);}}
            if(recovery) {
                if(data.isEmpty()||!PROTOCOL.equals(data.getProperty("protocol")))throw new IllegalStateException("Recognized native journal required");
                var old=ProcessHandle.of(Long.parseLong(data.getProperty("pid")));
                if(old.isPresent()&&old.get().isAlive()&&old.get().info().startInstant().map(i->i.toString().equals(data.getProperty("started"))).orElse(true))throw new IllegalStateException("Original native process still alive");
            } else {
                if(!data.isEmpty()&&!Set.of("RECOVERED","COMPLETE").contains(data.getProperty("state")))throw new IllegalStateException("Unfinished owned native journal; recover before retry");
                if(!data.isEmpty())Files.move(path,path.resolveSibling("run-"+UUID.randomUUID()+".properties"));
                data.clear();data.setProperty("protocol",PROTOCOL);data.setProperty("state","RUNNING");data.setProperty("completed","");data.setProperty("bundle",System.getenv("PHASE08_NATIVE_BUNDLE_SHA"));
                data.setProperty("pid",Long.toString(ProcessHandle.current().pid()));data.setProperty("started",ProcessHandle.current().info().startInstant().orElseThrow().toString());save();
            }
        }catch(Exception e){lock.release();channel.close();throw e;}
    }
    void company(UUID company,UUID account){if(!company.toString().startsWith("04a00000-"))throw new IllegalArgumentException();data.setProperty("company."+company,account.toString());data.setProperty("account."+account,"owned");save();}
    void account(UUID account){data.setProperty("account."+account,"owned");save();}
    Set<UUID> companies(){return ids("company.");}
    Set<UUID> accounts(){return ids("account.");}
    private Set<UUID> ids(String prefix){var ids=new LinkedHashSet<UUID>();for(String key:data.stringPropertyNames())if(key.startsWith(prefix)){UUID id=UUID.fromString(key.substring(prefix.length()));if(prefix.equals("company.")&&!id.toString().startsWith("04a00000-"))throw new IllegalStateException("Unrecognized journal company scope");ids.add(id);}return ids;}
    void checkpoint(String name){data.setProperty("checkpoint",name);save();System.out.println("CHECKPOINT "+name);}
    void passed(String name){var completed=new LinkedHashSet<>(Arrays.asList(data.getProperty("completed","").split(",")));completed.remove("");completed.add(name);data.setProperty("completed",String.join(",",completed));save();}
    void state(String value){data.setProperty("state",value);save();}
    private void save(){
        try {
            Path temp=Files.createTempFile(path.getParent(),"journal-",".tmp",PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            try {
                try(var out=Files.newOutputStream(temp)){data.store(out,"Native owned-fixture metadata only");}
                try(var sync=FileChannel.open(temp,StandardOpenOption.WRITE)){sync.force(true);}
                Files.move(temp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            } finally {Files.deleteIfExists(temp);}
        }catch(Exception e){throw new IllegalStateException("Native journal persistence failed",e);}
    }
    @Override public void close()throws Exception{try{lock.release();}finally{channel.close();}}
}
