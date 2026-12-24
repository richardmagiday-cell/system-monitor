package io.github.richardmagiday.sysmon.terminal;

import com.sun.jna.Platform;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.WinNT;
import com.sun.jna.platform.win32.Wincon;
import com.sun.jna.ptr.IntByReference;
import java.io.File;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Full-screen drawing with ANSI escape codes, on Windows consoles as well as Unix terminals. */
public final class Terminal {

    private static final String ALT_SCREEN_ON = "\u001b[?1049h";
    private static final String ALT_SCREEN_OFF = "\u001b[?1049l";
    private static final String CURSOR_HIDE = "\u001b[?25l";
    private static final String CURSOR_SHOW = "\u001b[?25h";
    private static final String HOME = "\u001b[H";
    private static final String CLEAR_LINE_END = "\u001b[K";
    private static final String CLEAR_BELOW = "\u001b[J";
    private static final int ENABLE_VIRTUAL_TERMINAL_PROCESSING = 0x0004;

    public record Size(int columns, int rows) {
    }

    private final PrintStream out = new PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.out), false,
            StandardCharsets.UTF_8);

    /**
     * Classic Windows consoles show escape codes as text unless virtual-terminal
     * processing is switched on for the output handle. Windows Terminal has it
     * on already. Returns false if the console refused.
     */
    public static boolean enableAnsi() {
        if (!Platform.isWindows()) {
            return true;
        }
        try {
            WinNT.HANDLE handle = Kernel32.INSTANCE.GetStdHandle(Wincon.STD_OUTPUT_HANDLE);
            IntByReference mode = new IntByReference();
            if (!Kernel32.INSTANCE.GetConsoleMode(handle, mode)) {
                return false;  // output is redirected, not a console
            }
            return Kernel32.INSTANCE.SetConsoleMode(handle, mode.getValue() | ENABLE_VIRTUAL_TERMINAL_PROCESSING);
        } catch (Throwable e) {
            return false;
        }
    }

    public static Size size() {
        try {
            if (Platform.isWindows()) {
                var info = new Wincon.CONSOLE_SCREEN_BUFFER_INFO();
                WinNT.HANDLE handle = Kernel32.INSTANCE.GetStdHandle(Wincon.STD_OUTPUT_HANDLE);
                if (Kernel32.INSTANCE.GetConsoleScreenBufferInfo(handle, info)) {
                    return new Size(info.srWindow.Right - info.srWindow.Left + 1, info.srWindow.Bottom - info.srWindow.Top + 1);
                }
            } else {
                Process stty = new ProcessBuilder("stty", "size").redirectInput(new File("/dev/tty")).start();
                if (stty.waitFor(1, TimeUnit.SECONDS) && stty.exitValue() == 0) {
                    String[] parts = new String(stty.getInputStream().readAllBytes(), StandardCharsets.US_ASCII).trim().split("\\s+");
                    return new Size(Integer.parseInt(parts[1]), Integer.parseInt(parts[0]));
                }
            }
        } catch (Exception | LinkageError ignored) {
            // fall through to the environment or a default
        }
        return new Size(envInt("COLUMNS", 100), envInt("LINES", 32));
    }

    private static int envInt(String name, int fallback) {
        try {
            return Integer.parseInt(System.getenv(name));
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    /** Switches to the alternate screen (so the shell's scrollback is left alone) and restores it on exit. */
    public void enter() {
        out.print(ALT_SCREEN_ON + CURSOR_HIDE);
        out.flush();
        Runtime.getRuntime().addShutdownHook(new Thread(this::leave));
    }

    public void leave() {
        out.print(CURSOR_SHOW + ALT_SCREEN_OFF);
        out.flush();
    }

    public void bell() {
        out.print('\u0007');
    }

    /** Redraws in place: overwrite each line and clear what's left, which avoids the flicker of a full clear. */
    public void draw(List<String> lines) {
        StringBuilder frame = new StringBuilder(HOME);
        for (int i = 0; i < lines.size(); i++) {
            frame.append(lines.get(i)).append(CLEAR_LINE_END);
            if (i < lines.size() - 1) {
                frame.append("\r\n");
            }
        }
        frame.append(CLEAR_BELOW);
        out.print(frame);
        out.flush();
    }
}
