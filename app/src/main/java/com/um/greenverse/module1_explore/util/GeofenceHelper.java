package com.um.greenverse.module1_explore.util;

import android.location.Location;

import com.um.greenverse.module1_explore.model.EcoSpot;

public class GeofenceHelper {

    public static float distanceToSpotMeters(Location userLocation, EcoSpot spot) {
        float[] results = new float[1];
        Location.distanceBetween(
                userLocation.getLatitude(), userLocation.getLongitude(),
                spot.getLatitude(), spot.getLongitude(),
                results
        );
        return results[0];
    }

    public static boolean isWithinRadius(Location userLocation, EcoSpot spot) {
        return distanceToSpotMeters(userLocation, spot) <= spot.getRadius();
    }

    public static Location createDemoLocation(EcoSpot spot) {
        Location simulated = new Location("demo_provider");
        simulated.setLatitude(spot.getLatitude());
        simulated.setLongitude(spot.getLongitude());
        return simulated;
    }
}