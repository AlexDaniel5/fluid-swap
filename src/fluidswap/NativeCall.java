package fluidswap;

import java.lang.invoke.MethodHandle;
import java.lang.reflect.Array;
import java.lang.reflect.Method;

/**
 * One C function of the shape {@code int f(int, void *buffer)}, called
 * through Java's foreign function API (java.lang.foreign, final in Java 22).
 * Windows' XInput, which reads Xbox-style gamepads, has that shape.
 *
 * <p>The game is built for Java 17, which has no such API, so it is reached
 * by reflection: on Java 17-21 {@link #find} simply finds nothing, and the
 * game runs without what needed it. No library outside the JDK is used.
 */
final class NativeCall {

    private final MethodHandle handle;
    private final Object segment;        // MemorySegment: the native buffer
    private final int size;
    private final Method ofArray;        // MemorySegment.ofArray(byte[])
    private final Method copyFrom;       // segment.copyFrom(MemorySegment)
    private final Method toArray;        // segment.toArray(ValueLayout.OfByte)
    private final Object javaByte;       // ValueLayout.JAVA_BYTE

    private NativeCall(MethodHandle handle, Object segment, int size, Method ofArray, Method copyFrom,
                       Method toArray, Object javaByte) {
        this.handle = handle;
        this.segment = segment;
        this.size = size;
        this.ofArray = ofArray;
        this.copyFrom = copyFrom;
        this.toArray = toArray;
        this.javaByte = javaByte;
    }

    /**
     * {@code symbol} from the first of {@code libraries} that has it, with a
     * native buffer of {@code bufferSize} bytes; or null if this Java has no
     * foreign function API, or no library has the symbol.
     */
    static NativeCall find(String[] libraries, String symbol, int bufferSize) {
        if (Runtime.version().feature() < 22) return null;
        try {
            Class<?> linkerC = Class.forName("java.lang.foreign.Linker");
            Class<?> arenaC = Class.forName("java.lang.foreign.Arena");
            Class<?> lookupC = Class.forName("java.lang.foreign.SymbolLookup");
            Class<?> layoutC = Class.forName("java.lang.foreign.MemoryLayout");
            Class<?> valueLayoutC = Class.forName("java.lang.foreign.ValueLayout");
            Class<?> ofByteC = Class.forName("java.lang.foreign.ValueLayout$OfByte");
            Class<?> descriptorC = Class.forName("java.lang.foreign.FunctionDescriptor");
            Class<?> segmentC = Class.forName("java.lang.foreign.MemorySegment");
            Class<?> optionC = Class.forName("java.lang.foreign.Linker$Option");

            Object arena = arenaC.getMethod("global").invoke(null);
            Object address = null;
            for (String lib : libraries) {
                try {
                    Object lookup = lookupC.getMethod("libraryLookup", String.class, arenaC).invoke(null, lib, arena);
                    java.util.Optional<?> found = (java.util.Optional<?>) lookupC.getMethod("find", String.class)
                            .invoke(lookup, symbol);
                    if (found.isPresent()) {
                        address = found.get();
                        break;
                    }
                } catch (java.lang.reflect.InvocationTargetException e) {
                    // That library isn't on this system: try the next.
                }
            }
            if (address == null) return null;

            Object javaInt = valueLayoutC.getField("JAVA_INT").get(null);
            Object pointer = valueLayoutC.getField("ADDRESS").get(null);
            Object args = Array.newInstance(layoutC, 2);
            Array.set(args, 0, javaInt);
            Array.set(args, 1, pointer);
            Object descriptor = descriptorC.getMethod("of", layoutC, args.getClass()).invoke(null, javaInt, args);
            Object linker = linkerC.getMethod("nativeLinker").invoke(null);
            MethodHandle handle = (MethodHandle) linkerC
                    .getMethod("downcallHandle", segmentC, descriptorC, Array.newInstance(optionC, 0).getClass())
                    .invoke(linker, address, descriptor, Array.newInstance(optionC, 0));
            Object segment = arenaC.getMethod("allocate", long.class).invoke(arena, (long) bufferSize);
            return new NativeCall(handle, segment, bufferSize,
                    segmentC.getMethod("ofArray", byte[].class),
                    segmentC.getMethod("copyFrom", segmentC),
                    segmentC.getMethod("toArray", ofByteC),
                    valueLayoutC.getField("JAVA_BYTE").get(null));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return null;
        }
    }

    /**
     * Call it with {@code arg} and a pointer to a copy of {@code buffer}
     * (which must be the size given to {@link #find}); the function's
     * writes to the buffer are copied back. Returns its result.
     */
    int call(int arg, byte[] buffer) {
        if (buffer.length != size) throw new IllegalArgumentException("buffer must be " + size + " bytes");
        try {
            copyFrom.invoke(segment, ofArray.invoke(null, (Object) buffer));
            int result = (Integer) handle.invokeWithArguments(arg, segment);
            byte[] out = (byte[]) toArray.invoke(segment, javaByte);
            System.arraycopy(out, 0, buffer, 0, size);
            return result;
        } catch (Throwable t) {
            throw new IllegalStateException("native call failed", t);
        }
    }
}
