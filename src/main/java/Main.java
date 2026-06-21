import java.io.File;
import java.util.ArrayList;
import java.util.List;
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

            List<String> argsList = parseArguments(input);
            if (argsList.isEmpty()) {
                continue;
            }

            String command = argsList.get(0);

            if (command.equals("exit")) {
                break;
            } else if (command.equals("echo")) {
                for (int i = 1; i < argsList.size(); i++) {
                    System.out.print(argsList.get(i));
                    if (i < argsList.size() - 1) {
                        System.out.print(" ");
                    }
                }
                System.out.println();
            } else if (command.equals("pwd")) {
                System.out.println(System.getProperty("user.dir"));
            } else if (command.equals("cd")) {
                String targetDir = argsList.size() > 1 ? argsList.get(1) : "";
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
                String targetCmd = argsList.size() > 1 ? argsList.get(1) : "";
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
                        ProcessBuilder pb = new ProcessBuilder(argsList);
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

    private static List<String> parseArguments(String input) {
        List<String> tokens = new ArrayList<>();
        StringBuilder currentArg = null;
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c == '\'') {
                if (inDoubleQuotes) {
                    currentArg.append(c);
                } else {
                    inSingleQuotes = !inSingleQuotes;
                    if (currentArg == null) {
                        currentArg = new StringBuilder();
                    }
                }
            } else if (c == '"') {
                if (inSingleQuotes) {
                    currentArg.append(c);
                } else {
                    inDoubleQuotes = !inDoubleQuotes;
                    if (currentArg == null) {
                        currentArg = new StringBuilder();
                    }
                }
            } else if (c == '\\') {
                if (inSingleQuotes) {
                    currentArg.append(c);
                } else if (inDoubleQuotes) {
                    if (i + 1 < input.length()) {
                        char nextChar = input.charAt(i + 1);
                        if (nextChar == '"' || nextChar == '\\' || nextChar == '$' || nextChar == '`') {
                            i++;
                            currentArg.append(nextChar);
                        } else {
                            currentArg.append(c);
                        }
                    } else {
                        currentArg.append(c);
                    }
                } else {
                    if (i + 1 < input.length()) {
                        i++;
                        char nextChar = input.charAt(i);
                        if (currentArg == null) {
                            currentArg = new StringBuilder();
                        }
                        currentArg.append(nextChar);
                    }
                }
            } else if (Character.isWhitespace(c)) {
                if (inSingleQuotes || inDoubleQuotes) {
                    currentArg.append(c);
                } else {
                    if (currentArg != null) {
                        tokens.add(currentArg.toString());
                        currentArg = null;
                    }
                }
            } else {
                if (currentArg == null) {
                    currentArg = new StringBuilder();
                }
                currentArg.append(c);
            }
        }

        if (currentArg != null) {
            tokens.add(currentArg.toString());
        }

        return tokens;
    }
}
