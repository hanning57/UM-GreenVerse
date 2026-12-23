package com.um.greenverse.module1_explore.model;

import android.location.Location;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.um.greenverse.core.EcoPointManager;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class CheckInRepository {

    public static final int CHECKIN_POINTS_REWARD = 20;

    public interface CheckInCallback {
        void onSuccess();
        void onAlreadyCheckedIn();
        void onError(String message);
    }

    public static void checkDuplicateAndSave(String uid, EcoSpot spot, Location userLocation,
                                             String base64Image, String caption,
                                             CheckInCallback callback) {
        FirebaseFirestore db = FirebaseFirestore.getInstance();
        String todayKey = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());

        db.collection("checkIns")
                .whereEqualTo("userId", uid)
                .whereEqualTo("spotId", spot.getSpotId())
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    SimpleDateFormat dayFormat = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
                    for (DocumentSnapshot doc : querySnapshot.getDocuments()) {
                        Timestamp ts = doc.getTimestamp("timestamp");
                        if (ts != null && todayKey.equals(dayFormat.format(ts.toDate()))) {
                            callback.onAlreadyCheckedIn();
                            return;
                        }
                    }
                    saveCheckIn(db, uid, spot, userLocation, base64Image, caption, callback);
                })
                .addOnFailureListener(e -> callback.onError("Failed to verify check-in status: " + e.getMessage()));
    }

    private static void saveCheckIn(FirebaseFirestore db, String uid, EcoSpot spot,
                                    Location userLocation, String base64Image,
                                    String caption, CheckInCallback callback) {
        DocumentReference docRef = db.collection("checkIns").document();
        CheckIn checkIn = new CheckIn(
                docRef.getId(),
                uid,
                spot.getSpotId(),
                spot.getSpotName(),
                userLocation.getLatitude(),
                userLocation.getLongitude(),
                base64Image,
                caption,
                CHECKIN_POINTS_REWARD,
                Timestamp.now()
        );

        docRef.set(checkIn)
                .addOnSuccessListener(aVoid -> {
                    EcoPointManager.awardPoints(
                            uid,
                            CHECKIN_POINTS_REWARD,
                            "Explore",
                            "Checked in at " + spot.getSpotName()
                    );
                    callback.onSuccess();
                })
                .addOnFailureListener(e -> callback.onError("Failed to save check-in: " + e.getMessage()));
    }
}