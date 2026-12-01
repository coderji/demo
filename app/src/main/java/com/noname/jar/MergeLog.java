package com.noname.jar;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.Closeable;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;

public class MergeLog {
    private static final String TAG = "MergeLog";
    private static final boolean DEBUG = false;

    private static final String TIME_PREFIX = "07-04 13:02:29.906803";
    private static final int TIME_NAME_LENGTH = 14;
    private static final int MAX_LINES_PER_FILE = 500000;
    private static final String[] LOG_FILE_MARKERS = new String[]{
            "crash", "events", "main", "kernel", "radio", "sys",
            "-c", "-e", "-m", "-k", "-r", "-s",
            "ANDROID_LOG", "EVENT_LOG", "RADIO_LOG",
    };
    private static final String[][] BUGREPORT_SECTIONS = new String[][]{
            {"EVENT LOG", "events_log.txt"},
            {"KERNEL LOG", "kernel_log.txt"},
            {"SYSTEM LOG", "sys_log.txt"},
    };

    private static void mergeFile(String[] files, String dir) {
        BufferedReader[] readers = new BufferedReader[files.length];
        for (int i = 0; i < files.length; i++) {
            try {
                readers[i] = new BufferedReader(new FileReader(files[i]));
            } catch (IOException e) {
                log("mergeFile open fail " + files[i], e);
            }
        }

        try {
            String[] heads = new String[readers.length];
            for (int i = 0; i < readers.length; i++) {
                heads[i] = nextTimedLine(readers[i]);
            }

            BufferedWriter writer = null;
            int line = 0;
            int fileIndex = 0;
            try {
                while (true) {
                    int min = findMin(heads);
                    if (min == -1) {
                        break;
                    }
                    // The output name is taken from the first line actually written,
                    // so a rotation that lands on an exhausted reader is still safe.
                    if (writer == null) {
                        writer = openOutput(dir, fileIndex, formatTime(heads[min]));
                    }
                    writer.write(heads[min]);
                    writer.newLine();
                    heads[min] = nextTimedLine(readers[min]);

                    line++;
                    if (line >= MAX_LINES_PER_FILE) {
                        writer.flush();
                        writer.close();
                        writer = null;
                        line = 0;
                        fileIndex++;
                    }
                }
            } finally {
                close(writer);
            }
        } catch (IOException e) {
            log("mergeFile fail", e);
        } finally {
            for (BufferedReader reader : readers) {
                close(reader);
            }
        }
    }

    private static BufferedWriter openOutput(String dir, int fileIndex, String time)
            throws IOException {
        String name = "log_" + String.format(Locale.US, "%03d", fileIndex) + "_" + time + ".txt";
        return new BufferedWriter(new FileWriter(new File(dir, name)));
    }

    private static String nextTimedLine(BufferedReader reader) throws IOException {
        if (reader == null) {
            return null;
        }
        String line;
        do {
            line = reader.readLine();
        } while (line != null && !containTime(line));
        return line;
    }

    private static int findMin(String[] strings) {
        int length = strings.length;
        int min = -1;
        for (int i = 0; i < length; i++) {
            if (strings[i] != null) {
                min = i;
                break;
            }
        }
        if (min >= 0) {
            for (int i = min + 1; i < length; i++) {
                if (strings[i] != null && compare(strings[min], strings[i]) > 0) {
                    min = i;
                }
            }
        }
        return min;
    }

    private static boolean containTime(String s) {
        return s != null && s.length() > TIME_PREFIX.length()
                && isDigit(s.charAt(0)) && isDigit(s.charAt(1))
                && s.charAt(2) == '-' && isDigit(s.charAt(3)) && isDigit(s.charAt(4))
                && s.charAt(5) == ' ';
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static int compare(String a, String b) {
        int length = Math.min(Math.min(a.length(), b.length()), TIME_PREFIX.length());
        for (int i = 0; i < length; i++) {
            if (a.charAt(i) != b.charAt(i)) {
                return a.charAt(i) < b.charAt(i) ? -1 : 1;
            }
        }
        return 0;
    }

    private static String formatTime(String start) {
        return start.substring(0, TIME_NAME_LENGTH)
                .replace(" ", "")
                .replace("-", "")
                .replace(":", "");
    }

    private static void close(Closeable c) {
        if (c != null) {
            try {
                c.close();
            } catch (IOException e) {
                log("mergeFile close fail", e);
            }
        }
    }

    private static void log(String s) {
        System.out.println(new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.getDefault()).format(new Date()) + " " + TAG + ": " + s);
    }

    private static void log(String s, Exception e) {
        log(s);
        e.printStackTrace();
    }

    private static void mergeDir(String dir) {
        File[] logs = new File(dir).listFiles();
        if (logs == null) {
            log("mergeDir not a directory: " + dir);
            return;
        }
        ArrayList<String> mergeLogList = new ArrayList<>();
        File bugreport = null;
        for (File log : logs) {
            if (log.getName().contains("bugreport")) {
                bugreport = log;
            } else if (needMerge(log.getName())) {
                mergeLogList.add(log.toString());
            }
        }
        if (bugreport != null) {
            log("mergeDir bugreport");
            writeExtractScript(bugreport, dir);
        } else if (!mergeLogList.isEmpty()) {
            log("mergeDir:" + mergeLogList);
            mergeFile(mergeLogList.toArray(new String[0]), dir);
        }
    }

    private static void writeExtractScript(File bugreport, String dir) {
        File mergeDir = new File(dir, "merge");
        String source = quote(bugreport.getPath());
        try (BufferedWriter bw = new BufferedWriter(new FileWriter(new File(dir, "merge.bat")))) {
            bw.write("mkdir merge");
            bw.newLine();
            for (String[] section : BUGREPORT_SECTIONS) {
                String target = quote(new File(mergeDir, section[1]).getPath());
                bw.write("sed -n '/------ " + section[0] + " .*/,/duration.*" + section[0]
                        + "/p' " + source + " > " + target);
                bw.newLine();
            }
            bw.flush();
        } catch (IOException e) {
            log("writeExtractScript", e);
        }
    }

    private static String quote(String path) {
        return "\"" + path + "\"";
    }

    private static boolean needMerge(String file) {
        for (String type : LOG_FILE_MARKERS) {
            if (file.contains(type)) {
                return true;
            }
        }
        return false;
    }

    public static void main(String[] args) {
        log("version 20251212");
        log("args:" + Arrays.toString(args));
        long begin = System.currentTimeMillis();
        if (args.length == 1) {
            mergeDir(args[0]);
        } else {
            log("usage: MergeLog <log-directory>");
        }
        long end = System.currentTimeMillis();
        log("done " + (end - begin) / 1000 + "s" + (end - begin) % 1000 + "ms");
    }
}
