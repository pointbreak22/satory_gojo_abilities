import java.io.*;
import java.util.zip.*;

/** Копия jar, где у всех классов номер версии понижен до 67, чтобы javac 23 мог компилировать против неё. */
public class Downgrade {
    public static void main(String[] args) throws IOException {
        try (ZipInputStream in = new ZipInputStream(new BufferedInputStream(new FileInputStream(args[0])));
             ZipOutputStream out = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(args[1])))) {
            ZipEntry e;
            int n = 0;
            while ((e = in.getNextEntry()) != null) {
                if (e.isDirectory()) continue;
                byte[] b = in.readAllBytes();
                if (e.getName().endsWith(".class") && b.length > 8 && ((b[6] & 0xff) << 8 | (b[7] & 0xff)) > 67) {
                    b[6] = 0; b[7] = 67; n++;
                }
                out.putNextEntry(new ZipEntry(e.getName()));
                out.write(b);
                out.closeEntry();
            }
            System.out.println("patched " + n);
        }
    }
}
