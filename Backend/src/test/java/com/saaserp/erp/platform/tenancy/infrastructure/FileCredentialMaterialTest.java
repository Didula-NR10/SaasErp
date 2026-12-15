package com.saaserp.erp.platform.tenancy.infrastructure;

import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import com.saaserp.erp.shared.tenant.application.credential.CredentialBinding.Purpose;
import com.saaserp.erp.shared.tenant.infrastructure.credential.FileCredentialMaterial;
import static org.junit.jupiter.api.Assertions.*;

class FileCredentialMaterialTest {
    @TempDir Path root;
    String key(){byte[] value=new byte[32];new SecureRandom().nextBytes(value);return Base64.getEncoder().encodeToString(value);}
    Path file(String name,String contents)throws Exception {
        Files.setPosixFilePermissions(root,PosixFilePermissions.fromString("rwx------"));
        Path file=root.resolve(name);Files.writeString(file,contents,StandardOpenOption.CREATE_NEW);Files.setPosixFilePermissions(file,PosixFilePermissions.fromString("rw-------"));return file;
    }
    String material(String purpose,String active,String key){return "database=hich_erp_test\npurpose="+purpose+"\nactive="+active+"\nkey."+active+"="+key+"\n";}
    @Test void readsProtectedVersionedKeysAndRejectsUnknownVersions()throws Exception {
        String active=key(),old=key();var f=file("runtime.properties",material("RUNTIME","current",active)+"key.old="+old+"\n");
        var loaded=new FileCredentialMaterial(f,"hich_erp_test",Purpose.RUNTIME);
        assertEquals("current",loaded.activeVersion());assertArrayEquals(Base64.getDecoder().decode(active),loaded.resolve("current").getEncoded());
        assertArrayEquals(Base64.getDecoder().decode(old),loaded.resolve("old").getEncoded());
        assertThrows(IllegalStateException.class,()->loaded.resolve("missing"));assertEquals("FileCredentialMaterial[REDACTED]",loaded.toString());
        assertEquals(((Number)Files.getAttribute(f,"unix:uid")).longValue(),FileCredentialMaterial.effectiveUid());
    }
    @Test void purposeDatabaseAndMissingActiveKeyFailClosed()throws Exception {
        var f=file("key.properties",material("MIGRATION","v1",key()));
        assertThrows(IllegalStateException.class,()->new FileCredentialMaterial(f,"hich_erp_test",Purpose.RUNTIME));
        assertThrows(IllegalStateException.class,()->new FileCredentialMaterial(f,"hich_erp",Purpose.MIGRATION));
        var missing=file("missing.properties","database=hich_erp_test\npurpose=RUNTIME\nactive=absent\nkey.other="+key()+"\n");
        assertThrows(IllegalStateException.class,()->new FileCredentialMaterial(missing,"hich_erp_test",Purpose.RUNTIME));
    }
    @Test void duplicateUnknownMalformedAndOversizedKeysReject()throws Exception {
        int index=0;
        for(String value:List.of(material("RUNTIME","v1",key())+"active=v2\n",material("RUNTIME","v1",key())+"unexpected=value\n",material("RUNTIME","v1","invalid"),material("RUNTIME","v1",Base64.getEncoder().encodeToString(new byte[16])),"x".repeat(65537),"invalid-line")){
            var f=file("invalid-"+(index++),value);assertThrows(IllegalStateException.class,()->new FileCredentialMaterial(f,"hich_erp_test",Purpose.RUNTIME));
        }
    }
    @Test void refusesReadableFilesDirectoriesAndSymlinks()throws Exception {
        var f=file("safe.properties",material("RUNTIME","v1",key()));
        Files.setPosixFilePermissions(f,PosixFilePermissions.fromString("rw-r-----"));assertThrows(IllegalStateException.class,()->new FileCredentialMaterial(f,"hich_erp_test",Purpose.RUNTIME));
        Files.setPosixFilePermissions(f,PosixFilePermissions.fromString("rw-------"));Files.setPosixFilePermissions(root,PosixFilePermissions.fromString("rwxr-x---"));
        assertThrows(IllegalStateException.class,()->new FileCredentialMaterial(f,"hich_erp_test",Purpose.RUNTIME));
        Files.setPosixFilePermissions(root,PosixFilePermissions.fromString("rwx------"));Path link=root.resolve("link");Files.createSymbolicLink(link,f);
        assertThrows(IllegalStateException.class,()->new FileCredentialMaterial(link,"hich_erp_test",Purpose.RUNTIME));
    }
    @Test void boundsVersionsAndDetectsCrossPurposeKeyReuse()throws Exception {
        String shared=key();var runtime=new FileCredentialMaterial(file("runtime",material("RUNTIME","v1",shared)),"hich_erp_test",Purpose.RUNTIME);
        var migration=new FileCredentialMaterial(file("migration",material("MIGRATION","v2",shared)),"hich_erp_test",Purpose.MIGRATION);
        var distinct=new FileCredentialMaterial(file("distinct",material("MIGRATION","v2",key())),"hich_erp_test",Purpose.MIGRATION);
        assertTrue(runtime.sharesMaterial(migration));assertFalse(runtime.sharesMaterial(distinct));
        var many=new StringBuilder(material("RUNTIME","v1",key()));for(int i=2;i<=17;i++)many.append("key.v").append(i).append('=').append(key()).append('\n');
        assertThrows(IllegalStateException.class,()->new FileCredentialMaterial(file("many",many.toString()),"hich_erp_test",Purpose.RUNTIME));
        assertThrows(IllegalStateException.class,()->FileCredentialMaterial.requireExecutionUid(FileCredentialMaterial.effectiveUid()+1));
    }
}
