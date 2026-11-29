import java.lang.reflect.*;
import java.util.*;
import java.util.jar.*;

/** Печатает сигнатуры классов из jar через рефлексию (без статической инициализации). */
public class Inspect {
    public static void main(String[] args) throws Exception {
        String mode = args[0];
        ClassLoader cl = Inspect.class.getClassLoader();
        if (mode.equals("list")) {
            String jar = args[1];
            String re = args[2];
            try (JarFile jf = new JarFile(jar)) {
                for (Enumeration<JarEntry> en = jf.entries(); en.hasMoreElements();) {
                    String n = en.nextElement().getName();
                    if (n.endsWith(".class") && n.matches(re)) System.out.println(n);
                }
            }
            return;
        }
        for (int i = 1; i < args.length; i++) {
            try {
                dump(Class.forName(args[i], false, cl));
            } catch (Throwable t) {
                System.out.println("!! " + args[i] + " : " + t);
            }
        }
    }

    static void dump(Class<?> c) {
        System.out.println("=== " + Modifier.toString(c.getModifiers()) + " " + c.getName());
        if (c.getGenericSuperclass() != null) System.out.println("  extends " + c.getGenericSuperclass().getTypeName());
        for (Type t : c.getGenericInterfaces()) System.out.println("  implements " + t.getTypeName());
        try {
            for (Field f : c.getDeclaredFields())
                System.out.println("  F " + Modifier.toString(f.getModifiers()) + " " + f.getGenericType().getTypeName() + " " + f.getName());
        } catch (Throwable t) { System.out.println("  F !! " + t); }
        try {
            for (Constructor<?> k : c.getDeclaredConstructors())
                System.out.println("  C " + Modifier.toString(k.getModifiers()) + " (" + params(k.getGenericParameterTypes()) + ")");
        } catch (Throwable t) { System.out.println("  C !! " + t); }
        try {
            for (Method m : c.getDeclaredMethods())
                System.out.println("  M " + Modifier.toString(m.getModifiers()) + " " + m.getGenericReturnType().getTypeName() + " " + m.getName() + "(" + params(m.getGenericParameterTypes()) + ")");
        } catch (Throwable t) { System.out.println("  M !! " + t); }
    }

    static String params(Type[] ts) {
        StringBuilder sb = new StringBuilder();
        for (Type t : ts) { if (sb.length() > 0) sb.append(", "); sb.append(t.getTypeName()); }
        return sb.toString();
    }
}
