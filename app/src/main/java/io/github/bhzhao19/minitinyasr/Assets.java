package io.github.bhzhao19.minitinyasr;

import android.content.res.AssetManager;
import android.util.AtomicFile;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PushbackInputStream;
import java.util.zip.GZIPInputStream;

final class Assets {
    static void extract(AssetManager assets, String path, File target, boolean gzip) throws IOException {
        AtomicFile file = new AtomicFile(target);
        if (target.isFile() && target.length() > 0) return;
        InputStream source;
        try {
            source = assets.open(path);
        } catch (IOException exception) {
            if (!gzip || !path.endsWith(".gz")) throw exception;
            source = assets.open(path.substring(0, path.length() - 3));
        }
        try (PushbackInputStream input = new PushbackInputStream(source, 2)) {
            byte[] magic = new byte[2];
            int count = input.read(magic);
            if (count > 0) input.unread(magic, 0, count);
            boolean compressed = gzip && count == 2 && magic[0] == 31 && (magic[1] & 255) == 139;
            try (InputStream decoded = compressed ? new GZIPInputStream(input) : input) {
                FileOutputStream output = file.startWrite();
                try {
                    byte[] buffer = new byte[65536];
                    for (int n; (n = decoded.read(buffer)) != -1;) output.write(buffer, 0, n);
                    output.getFD().sync();
                    file.finishWrite(output);
                } catch (IOException | RuntimeException exception) {
                    file.failWrite(output);
                    throw exception;
                }
            }
        }
    }

    static void extractTree(AssetManager assets, String path, File target) throws IOException {
        String[] entries = assets.list(path);
        if (entries != null && entries.length > 0) {
            for (String entry : entries) extractTree(assets, path + "/" + entry, new File(target, entry));
        } else {
            extract(assets, path, target, false);
        }
    }

    private Assets() {}
}
