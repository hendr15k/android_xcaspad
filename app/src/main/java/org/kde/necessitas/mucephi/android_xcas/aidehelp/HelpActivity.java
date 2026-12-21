package org.kde.necessitas.mucephi.android_xcas.aidehelp;

import android.content.Intent;
import android.content.SharedPreferences;
import androidx.appcompat.app.AppCompatActivity;
import android.os.Bundle;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.appcompat.widget.SearchView;
import android.view.Menu;
import android.view.MenuItem;

import org.json.JSONObject;
import org.kde.necessitas.mucephi.android_xcas.AppSpace;
import org.kde.necessitas.mucephi.android_xcas.R;

import java.util.List;

public class HelpActivity extends AppCompatActivity {

    private final static int ACTIVITY_HELP = 0;

    private String index_lang_help;

    private RecyclerView mRecyclerView;
    private RecyclerView.Adapter mAdapter;
    private RecyclerView.LayoutManager mLayoutManager;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_help);
        fixEdgeToEdgeActionBarOverlap();

        SharedPreferences settings = getSharedPreferences(AppSpace.PREFS_XCASPAD, 0);
        index_lang_help = settings.getString("lang_help", "2");


        mRecyclerView = (RecyclerView) findViewById(R.id.recycler_help);

        mLayoutManager = new LinearLayoutManager(this);
        mRecyclerView.setLayoutManager(mLayoutManager);

        mRecyclerView.setHasFixedSize(true);

        List<JSONObject> mDataset = AideParser.getJSONhelpDataset(this, index_lang_help);

        mAdapter = new AdapterHelp(mDataset, new AdapterHelp.RowCickListener() {
            @Override
            public void onRowClick(Bundle params) {

                Intent functionDetailed = new Intent(getApplicationContext(), HelpDetailActivity.class);
                functionDetailed.putExtras(params);
                startActivityForResult(functionDetailed, ACTIVITY_HELP);
            }
        });

        mRecyclerView.setAdapter(mAdapter);

    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if(requestCode == ACTIVITY_HELP){
            if(resultCode == RESULT_OK){
                setResult(RESULT_OK, data);
                finish();
            }
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.search_help, menu);

        final MenuItem searchItem = menu.findItem(R.id.txt_help_search);
        final SearchView searchView = (SearchView) searchItem.getActionView();

        searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
            @Override
            public boolean onQueryTextSubmit(String query) {
                if (mAdapter instanceof AdapterHelp) {
                    ((AdapterHelp) mAdapter).filter(query);
                }
                searchItem.collapseActionView();
                return true;
            }

            @Override
            public boolean onQueryTextChange(String newText) {
                ((AdapterHelp)mAdapter).filter(newText);
                return true;
            }
        });

        return true;
    }



    /** API 35+ enforces edge-to-edge: AppCompat 1.6's ActionBarOverlayLayout
     *  offsets content by the action-bar height from the window top, but the
     *  window is already inset by the status bar, so content slides under the
     *  action bar. Pad the root by the status-bar height to push it down. */
    private void fixEdgeToEdgeActionBarOverlap() {
        if (android.os.Build.VERSION.SDK_INT < 35) {
            return;
        }
        int statusBar = 0;
        int resId = getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (resId > 0) {
            statusBar = getResources().getDimensionPixelSize(resId);
        }
        int navBar = 0;
        int navId = getResources().getIdentifier("navigation_bar_height", "dimen", "android");
        if (navId > 0) {
            navBar = getResources().getDimensionPixelSize(navId);
        }
        if (statusBar <= 0 && navBar <= 0) {
            return;
        }
        android.view.ViewGroup content = findViewById(android.R.id.content);
        if (content != null && content.getChildCount() > 0) {
            android.view.View root = content.getChildAt(0);
            root.setPadding(root.getPaddingLeft(), root.getPaddingTop() + statusBar,
                    root.getPaddingRight(), root.getPaddingBottom() + navBar);
        }
    }
}
