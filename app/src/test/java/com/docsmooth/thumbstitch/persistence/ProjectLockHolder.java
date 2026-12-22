package com.docsmooth.thumbstitch.persistence;

import java.io.RandomAccessFile;

public final class ProjectLockHolder {
    public static void main(String[] args) throws Exception {
        try (var file = new RandomAccessFile(args[0], "rw");
             var lock = file.getChannel().lock()) {
            System.out.println("locked");
            System.in.read();
        }
    }
}
