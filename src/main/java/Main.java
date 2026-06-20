} else if (cmd.equals("cd")) {
    String path = parts[1];
    File dir = new File(path);
    if (!dir.isAbsolute()) {
        dir = new File(currentDir, path);
    }
    if (dir.isDirectory()) {
        currentDir = dir.getCanonicalPath();
    } else {
        System.out.println("cd: " + path + ": No such file or directory");
    }
}