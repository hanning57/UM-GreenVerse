package com.um.greenverse;

import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import androidx.navigation.ui.AppBarConfiguration;
import androidx.navigation.ui.NavigationUI;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.navigation.NavigationView;
import com.um.greenverse.core.SessionManager;

public class MainActivity extends AppCompatActivity {

    private DrawerLayout drawerLayout;
    private NavigationView navigationView;
    private BottomNavigationView bottomNavigationView;
    private NavController navController;
    private AppBarConfiguration appBarConfiguration;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        MaterialToolbar toolbar = findViewById(R.id.toolbar_main);
        setSupportActionBar(toolbar);

        drawerLayout = findViewById(R.id.drawer_layout);
        navigationView = findViewById(R.id.nav_view);
        bottomNavigationView = findViewById(R.id.bottom_navigation);

        updateDrawerGreeting();

        NavHostFragment navHostFragment = (NavHostFragment) getSupportFragmentManager()
                .findFragmentById(R.id.nav_host_fragment);
        if (navHostFragment != null) {
            navController = navHostFragment.getNavController();

            // Top-level tabs show the hamburger icon; EcoRank, Login, and Register show the Back/Up arrow
            appBarConfiguration = new AppBarConfiguration.Builder(
                    R.id.homeFragment,
                    R.id.exploreFragment,
                    R.id.ecoWatchFragment,
                    R.id.ecoConnectFragment,
                    R.id.profileFragment
            ).setOpenableLayout(drawerLayout).build();

            NavigationUI.setupActionBarWithNavController(this, navController, appBarConfiguration);
            NavigationUI.setupWithNavController(bottomNavigationView, navController);
            NavigationUI.setupWithNavController(navigationView, navController);

            // Ensure tapping Home in Bottom Navigation always pops back to homeFragment
            bottomNavigationView.setOnItemSelectedListener(item -> {
                if (item.getItemId() == R.id.homeFragment) {
                    navController.popBackStack(R.id.homeFragment, false);
                    return true;
                }
                return NavigationUI.onNavDestinationSelected(item, navController);
            });

            // Ensure tapping Home in the Drawer always pops back to homeFragment and closes the drawer
            navigationView.setNavigationItemSelectedListener(item -> {
                boolean handled;
                if (item.getItemId() == R.id.homeFragment) {
                    navController.popBackStack(R.id.homeFragment, false);
                    handled = true;
                } else {
                    handled = NavigationUI.onNavDestinationSelected(item, navController);
                }
                if (handled) {
                    drawerLayout.closeDrawer(GravityCompat.START);
                }
                return handled;
            });

            // If user isn't logged in on fresh launch, send them to Login
            if (savedInstanceState == null && !new SessionManager(this).isLoggedIn()) {
                navController.navigate(R.id.loginFragment);
            }
        }
    }

    @Override
    public boolean onSupportNavigateUp() {
        return (navController != null && NavigationUI.navigateUp(navController, appBarConfiguration))
                || super.onSupportNavigateUp();
    }

    public void updateDrawerGreeting() {
        View headerView = navigationView.getHeaderView(0);
        TextView tvGreeting = headerView.findViewById(R.id.tv_nav_header_greeting);

        SessionManager session = new SessionManager(this);
        if (session.isLoggedIn()) {
            String userName = session.getUserName();
            if (userName != null && !userName.trim().isEmpty()) {
                tvGreeting.setText("Hi, " + userName.trim() + "!");
                return;
            }
        }
        tvGreeting.setText("Hi, User!");
    }
}