package com.um.greenverse.module1_explore.util;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

public class ExploreImageHelper {

    // Use Base64 as Firebase Storage need upgrade plan.
    public static String encodeToBase64(Context context, Bitmap bitmap, Uri imageUri) {
        try {
            Bitmap source = bitmap;
            if (source == null && imageUri != null && context != null) {
                try (InputStream inputStream = context.getContentResolver().openInputStream(imageUri)) {
                    source = BitmapFactory.decodeStream(inputStream);
                }
            }
            if (source == null) return "";

            int maxSize = 600;
            int width = source.getWidth();
            int height = source.getHeight();
            float scale = Math.min((float) maxSize / width, (float) maxSize / height);
            if (scale < 1f) {
                source = Bitmap.createScaledBitmap(source,
                        Math.round(width * scale),
                        Math.round(height * scale),
                        true);
            }

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            source.compress(Bitmap.CompressFormat.JPEG, 60, baos);
            return "data:image/jpeg;base64," + Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
        } catch (Exception e) {
            return "";
        }
    }
}