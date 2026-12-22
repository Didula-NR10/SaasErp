package com.saaserp.erp.shared.tenant.infrastructure.credential;

import java.nio.file.*;
import java.nio.channels.OverlappingFileLockException;
import java.util.*;

/** Real file/lock/crash-resume checks in a new temporary directory; never opens PostgreSQL. */
public final class NativeJournalSelfTest {
    private static void require(boolean value){if(!value)throw new IllegalStateException("Journal self-test failed");}
    public static void main(String[] args)throws Exception {
        if(args.length==1){
            switch(args[0]) {
                case "seed" -> {try(var j=new NativeAcceptanceJournal(false)){j.company(UUID.fromString("04a00000-0000-0000-0000-000000000001"),UUID.randomUUID());j.checkpoint("self-test");require(j.companies().size()==1);}}
                case "deny" -> {try(var ignored=new NativeAcceptanceJournal(false)){throw new AssertionError("Unfinished journal was accepted");}catch(IllegalStateException expected){require(expected.getMessage().contains("Unfinished owned native journal"));}}
                case "recover" -> {try(var j=new NativeAcceptanceJournal(true)){require(j.companies().size()==1);j.state("RECOVERED");}}
                case "lock" -> {try(var j=new NativeAcceptanceJournal(false)){try(var ignored=new NativeAcceptanceJournal(false)){throw new AssertionError("Overlapping run accepted");}catch(OverlappingFileLockException expected){/* Exact same-JVM lock denial. */}j.state("COMPLETE");}}
                default -> throw new IllegalArgumentException();
            }
            return;
        }
        Path root=Files.createTempDirectory("phase08-journal-test-");
        try {
            String cp=Arrays.stream(System.getProperty("java.class.path").split(java.util.regex.Pattern.quote(java.io.File.pathSeparator))).map(p->Path.of(p).toAbsolutePath().toString()).collect(java.util.stream.Collectors.joining(java.io.File.pathSeparator));
            String javaExecutable=Path.of(System.getProperty("java.home"),"bin","java").toString();
            for(String action:List.of("seed","deny","recover","lock")){
                var process=new ProcessBuilder(javaExecutable,"-cp",cp,NativeJournalSelfTest.class.getName(),action).directory(root.toFile()).inheritIO();
                process.environment().keySet().removeIf(k->k.startsWith("DB_")||k.startsWith("TEST_DB_")||k.startsWith("PG"));
                process.environment().put("PHASE08_NATIVE_BUNDLE_SHA","0".repeat(64));require(process.start().waitFor()==0);
            }
            require(Files.getPosixFilePermissions(root.resolve("target/phase08-native/run.properties")).equals(java.nio.file.attribute.PosixFilePermissions.fromString("rw-------")));
            System.out.println("PASS real journal persistence, unfinished-run denial, dead-process recovery, overlapping-lock denial and private file mode; no database execution");
        } finally {try(var files=Files.walk(root)){for(Path p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
    }
}
