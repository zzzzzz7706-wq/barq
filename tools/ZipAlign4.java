import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Pure-Java 4-byte APK aligner compatible with Android 11+ (targetSdk 30+) uncompressed resources.arsc requirement.
 */
public final class ZipAlign4 {

    private static final class CountingOut extends FilterOutputStream {
        long count = 0;

        CountingOut(OutputStream out) {
            super(out);
        }

        @Override
        public void write(int b) throws IOException {
            out.write(b);
            count++;
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            out.write(b, off, len);
            count += len;
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            System.err.println("Usage: java ZipAlign4 <in.apk> <out.apk>");
            System.exit(1);
        }

        byte[] buf = new byte[16384];
        try (ZipFile zf = new ZipFile(args[0]);
             CountingOut cos = new CountingOut(new FileOutputStream(args[1]));
             ZipOutputStream zos = new ZipOutputStream(cos, StandardCharsets.UTF_8)) {

            Enumeration<? extends ZipEntry> entries = zf.entries();
            while (entries.hasMoreElements()) {
                ZipEntry inEntry = entries.nextElement();
                String name = inEntry.getName();
                if (name.startsWith("META-INF/") &&
                    (name.endsWith(".SF") || name.endsWith(".RSA") || name.endsWith(".DSA") || name.equals("META-INF/MANIFEST.MF"))) {
                    continue;
                }

                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                try (InputStream is = zf.getInputStream(inEntry)) {
                    int n;
                    while ((n = is.read(buf)) > 0) {
                        baos.write(buf, 0, n);
                    }
                }
                byte[] raw = baos.toByteArray();

                ZipEntry outEntry = new ZipEntry(name);
                // Fixed DOS epoch timestamp prevents extended timestamp extra fields
                outEntry.setTime(315561600000L);

                if (inEntry.getMethod() == ZipEntry.STORED || name.equals("resources.arsc")) {
                    CRC32 crc = new CRC32();
                    crc.update(raw);
                    outEntry.setMethod(ZipEntry.STORED);
                    outEntry.setSize(raw.length);
                    outEntry.setCompressedSize(raw.length);
                    outEntry.setCrc(crc.getValue());

                    int nameLen = name.getBytes(StandardCharsets.UTF_8).length;
                    long unpaddedDataOffset = cos.count + 30L + nameLen;
                    int pad = (int) ((4L - (unpaddedDataOffset % 4L)) % 4L);
                    if (pad > 0) {
                        // Android zipalign TLV header 0xD935 (4 bytes + pad bytes -> same mod 4)
                        ByteBuffer extra = ByteBuffer.allocate(4 + pad).order(ByteOrder.LITTLE_ENDIAN);
                        extra.putShort((short) 0xD935);
                        extra.putShort((short) pad);
                        outEntry.setExtra(extra.array());
                    }
                } else {
                    outEntry.setMethod(ZipEntry.DEFLATED);
                }

                zos.putNextEntry(outEntry);
                zos.write(raw);
                zos.closeEntry();
            }
        }
    }
}
