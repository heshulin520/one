package dev.instrument.diagnostics;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;

/** Only fixed test destinations inside this test APK's emulator sandbox. */
public final class ExportTestProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri uri) { return "application/json"; }
    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        String test = uri.getLastPathSegment();
        if (!"compatible".equals(test) && !"unsupported".equals(test) && !"zero-read".equals(test))
            throw new FileNotFoundException("Unknown test path");
        if ("unsupported".equals(test) || "wt".equals(mode))
            throw new UnsupportedOperationException("Injected provider failure");
        File file = new File(getContext().getFilesDir(), test + "-runtime.json");
        if ("w".equals(mode)) return ParcelFileDescriptor.open(file,
                ParcelFileDescriptor.MODE_WRITE_ONLY | ParcelFileDescriptor.MODE_CREATE
                        | ParcelFileDescriptor.MODE_TRUNCATE);
        if (!"r".equals(mode)) throw new FileNotFoundException("Unknown test mode");
        if ("zero-read".equals(test)) {
            file = new File(getContext().getFilesDir(), "empty-runtime.json");
            try (FileOutputStream output = new FileOutputStream(file)) { output.flush(); }
            catch (IOException failure) { throw new FileNotFoundException("Empty test file unavailable"); }
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        throw new UnsupportedOperationException("Not a query test");
    }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String selection, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) {
        throw new UnsupportedOperationException();
    }
}
