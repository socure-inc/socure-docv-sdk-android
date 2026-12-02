package com.socure.docv.sdk.sample

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.widget.Button
import android.widget.Toast
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.snackbar.Snackbar
import com.socure.docv.capturesdk.api.SocureDocVContext
import com.socure.docv.capturesdk.api.SocureSdk
import com.socure.docv.capturesdk.common.utils.SocureDocVFailure
import com.socure.docv.capturesdk.common.utils.SocureDocVSuccess
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "MainActivity"
private const val RISKOS_API_KEY = "YOUR_RISKOS_API_KEY"
private const val PUBLIC_KEY = "YOUR_PUBLIC_KEY"
private const val WORKFLOW_NAME = "YOUR_WORKFLOW_NAME"

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        findViewById<Button>(R.id.actionStartSocureDocvSDK).setOnClickListener {
            //optional camera permission check before launching Socure SDK
            if (isCameraPermissionGranted()) {
                launchSocureSdk()
            } else {
                requestPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }
    }

    // initiate Socure SDK
    private fun launchSocureSdk() {
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching {
                evaluation()
                    .createEvaluation(
                        riskOsHeaders(RISKOS_API_KEY),
                        docvEvaluationRequest(
                            id = UUID.randomUUID().toString(),
                            workflow = WORKFLOW_NAME,
                            timestamp = evaluationTimestamp(),
                            useCaseKey = "socure_default"
                        )
                    )
                    .docvTransactionToken()
                    ?: error("No SocureDocRequest enrichment in the evaluation response")
            }.onSuccess { docvTransactionToken ->
                startForResult.launch(
                    SocureSdk.getIntent(
                        this@MainActivity,
                        SocureDocVContext(
                            docvTransactionToken,
                            PUBLIC_KEY,
                            false,
                            null,
                            null
                        )
                    )
                )
            }.onFailure {
                    Log.e(TAG, "Failed to get transaction token", it)
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            this@MainActivity,
                            "Failed to get transaction token",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
        }
    }

    // handle response from Socure SDK
    private var startForResult =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result: ActivityResult ->
            result.data?.let {
                SocureSdk.getResult(it) { result ->
                    Log.d(TAG, "onResult called: $result")
                    if (result is SocureDocVSuccess) {
                        Toast.makeText(
                            this@MainActivity,
                            "onSuccess called: ${result.deviceSessionToken}",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        val error = result as? SocureDocVFailure
                        Toast.makeText(
                            this@MainActivity,
                            "onError called: ${error?.deviceSessionToken}, ${error?.error}",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }

    // is camera permission granted
    private fun isCameraPermissionGranted() = ContextCompat.checkSelfPermission(
        this,
        Manifest.permission.CAMERA
    ) == PackageManager.PERMISSION_GRANTED

    // handles permission response
    private val requestPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { isGranted: Boolean ->
            if (isGranted) {
                launchSocureSdk()
            } else {
                Snackbar.make(
                    findViewById(R.id.actionStartSocureDocvSDK),
                    "Require Camera access",
                    Snackbar.LENGTH_INDEFINITE
                )
                    .setAction(
                        "Allow"
                    ) {
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        intent.data = Uri.fromParts("package", packageName, null)
                        startActivity(intent)
                    }
                    .show()
            }
        }
}
