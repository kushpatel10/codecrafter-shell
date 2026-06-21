import java.io.File;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner sc = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            if (!sc.hasNextLine()) {
                break;
            }
            String input = sc.nextLine().trim();
            if (input.isEmpty()) {
                continue;
            }

            String[] parts = input.split(" ", 2);
            String command = parts[0];
            String arg = parts.length > 1 ? parts[1] : "";

            if (command.equals("exit")) {
                break;
            } else if (command.equals("echo")) {
                System.out.println(arg);
            } else if (command.equals("pwd")) {
                System.out.println(System.getProperty("user.dir"));
            } else if (command.equals("cd")) {
                String targetDir = arg.trim();
                if (targetDir.isEmpty() || targetDir.equals("~")) {
                    targetDir = System.getenv("HOME");
                    if (targetDir == null) {
                        targetDir = System.getProperty("user.home");
                    }
                } else if (targetDir.startsWith("~/")) {
                    String home = System.getenv("HOME");
                    if (home == null) {
                        home = System.getProperty("user.home");
                    }
                    targetDir = home + targetDir.substring(1);
                }

                File dir = new File(targetDir);
                if (!dir.isAbsolute()) {
                    dir = new File(System.getProperty("user.dir"), targetDir);
                }

                if (dir.exists() && dir.isDirectory()) {
                    try {
                        System.setProperty("user.dir", dir.getCanonicalPath());
                    } catch (Exception e) {
                        System.setProperty("user.dir", dir.getAbsolutePath());
                    }
                } else {
                    System.out.println("cd: " + targetDir + ": No such file or directory");
                }
            } else if (command.equals("type")) {
                String targetCmd = arg.trim();
                if (isBuiltin(targetCmd)) {
                    System.out.println(targetCmd + " is a shell builtin");
                } else {
                    String path = getExecutablePath(targetCmd);
                    if (path != null) {
                        System.out.println(targetCmd + " is " + path);
                    } else {
                        System.out.println(targetCmd + ": not found");
                    }
                }
            } else {
                String path = getExecutablePath(command);
                if (path != null) {
                    try {
                        String[] cmdArgs = input.split("\\s+");
                        ProcessBuilder pb = new ProcessBuilder(cmdArgs);
                        pb.directory(new File(System.getProperty("user.dir")));
                        pb.inheritIO();
                        Process process = pb.start();
                        process.waitFor();
                    } catch (Exception e) {
                        System.out.println(command + ": command not found");
                    }
                } else {
                    System.out.println(command + ": command not found");
                }
            }
        }
    }

    private static boolean isBuiltin(String cmd) {
        return cmd.equals("echo") || cmd.equals("exit") || cmd.equals("type") || cmd.equals("pwd") || cmd.equals("cd");
    }

    private static String getExecutablePath(String command) {
        if (command.contains("/") || command.contains(File.separator)) {
            File file = new File(command);
            if (!file.isAbsolute()) {
                file = new File(System.getProperty("user.dir"), command);
            }
            if (file.exists() && file.canExecute() && file.isFile()) {
                return file.getAbsolutePath();
            }
            return null;
        }
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) {
            return null;
        }
        String[] dirs = pathEnv.split(File.pathSeparator);
        for (String dir : dirs) {
            File file = new File(dir, command);
            if (file.exists() && file.canExecute() && file.isFile()) {
                return file.getAbsolutePath();
            }
        }
        return null;
    }
}
