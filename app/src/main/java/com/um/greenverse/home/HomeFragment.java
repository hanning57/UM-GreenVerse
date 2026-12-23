package com.um.greenverse;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.Navigation;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.um.greenverse.core.SessionManager;

import java.util.Calendar;

/** Central homepage dashboard for UM-GreenVerse. */
public class HomeFragment extends Fragment {

    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();

    private TextView tvGreeting;
    private TextView tvPoints;
    private TextView tvDailyTip;
    private ListenerRegistration userListener;

    private static final String[] ECO_TIPS = {
            "Bring a reusable bottle to KK dining halls.",
            "Switch off air-conditioning and lights before leaving tutorial rooms.",
            "Sort recyclables into paper, plastic, and aluminum bins on campus.",
            "Take the UM shuttle or walk between faculties to cut campus emissions.",
            "Report overflowing bins or water leaks early in EcoWatch.",
            "Bring your own food container when buying lunch at campus cafes."
    };

    public HomeFragment() {
        // Required empty public constructor.
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_home, container, false);

        tvGreeting = view.findViewById(R.id.tv_home_greeting);
        tvPoints = view.findViewById(R.id.tv_home_points);
        tvDailyTip = view.findViewById(R.id.tv_daily_eco_tip);

        bindGreeting();
        bindDailyTip();
        bindQuickActions(view);
        listenToEcoPoints();

        return view;
    }

    private void bindGreeting() {
        String name = new SessionManager(requireContext()).getUserName();
        if (name == null || name.trim().isEmpty()) {
            name = "UM Student";
        }
        tvGreeting.setText("Hi, " + name.trim() + "!");
    }

    private void bindDailyTip() {
        int dayOfYear = Calendar.getInstance().get(Calendar.DAY_OF_YEAR);
        String tip = ECO_TIPS[dayOfYear % ECO_TIPS.length];
        tvDailyTip.setText(tip);
    }

    private void bindQuickActions(View view) {
        // IDs match the destinations we will wire in res/navigation/nav_graph.xml in Step 3
        view.findViewById(R.id.card_action_explore)
                .setOnClickListener(v -> Navigation.findNavController(v).navigate(R.id.exploreFragment));

        view.findViewById(R.id.card_action_ecowatch)
                .setOnClickListener(v -> Navigation.findNavController(v).navigate(R.id.ecoWatchFragment));

        view.findViewById(R.id.card_action_ecoconnect)
                .setOnClickListener(v -> Navigation.findNavController(v).navigate(R.id.ecoConnectFragment));

        view.findViewById(R.id.card_action_ecorank)
                .setOnClickListener(v -> Navigation.findNavController(v).navigate(R.id.ecoRankFragment));

        view.findViewById(R.id.btn_visit_featured_spot)
                .setOnClickListener(v -> Navigation.findNavController(v).navigate(R.id.exploreFragment));
    }

    private void listenToEcoPoints() {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            tvPoints.setText("0 pts");
            return;
        }
        userListener = db.collection("users").document(user.getUid())
                .addSnapshotListener((snapshot, error) -> {
                    if (!isAdded() || snapshot == null || !snapshot.exists()) return;
                    Long stored = snapshot.getLong("ecoPoints");
                    long points = stored == null ? 0L : stored;
                    tvPoints.setText(points + " pts");
                });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (userListener != null) {
            userListener.remove();
            userListener = null;
        }
    }
}