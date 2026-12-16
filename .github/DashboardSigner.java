import com.android.apksig.ApkSigner;
import com.android.apksig.ApkVerifier;
import java.io.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.util.*;

public class DashboardSigner {
    public static void main(String[] args) throws Exception {
        String[] fields = new BufferedReader(new InputStreamReader(System.in)).readLine().strip().split(":", 2);
        char[] password = fields[0].toCharArray();
        KeyStore ks = KeyStore.getInstance("PKCS12");
        ks.load(new ByteArrayInputStream(Base64.getDecoder().decode(fields[1])), password);
        X509Certificate cert = (X509Certificate) ks.getCertificate("dashboard");
        String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(cert.getEncoded()));
        if (!digest.equals("8a398f816d87e7c860fe7fc5b754825b76499c93f0f4938cb77a561f92d386a0"))
            throw new SecurityException("Wrong Dashboard certificate");
        var signer = new ApkSigner.SignerConfig.Builder("dashboard",
            (PrivateKey) ks.getKey("dashboard", password), List.of(cert)).build();
        File out = new File(args[1]);
        new ApkSigner.Builder(List.of(signer)).setInputApk(new File(args[0])).setOutputApk(out)
            .setV1SigningEnabled(false).setV2SigningEnabled(true).setV3SigningEnabled(true)
            .setV4SigningEnabled(false).build().sign();
        var result = new ApkVerifier.Builder(out).build().verify();
        if (!result.isVerified() || !result.getSignerCertificates().equals(List.of(cert)))
            throw new SecurityException("APK verification failed: " + result.getErrors());
        System.out.println("Verified APK " + digest);
    }
}
