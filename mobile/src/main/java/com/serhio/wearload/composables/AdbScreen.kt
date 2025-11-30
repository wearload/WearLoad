package com.serhio.wearload.composables

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope // Moved this import to the top
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.serhio.wearload.AdbViewModel
import com.serhio.wearload.R
import com.serhio.wearload.models.AdbSetupStep
import kotlinx.coroutines.launch // Moved this import to the top
import androidx.compose.ui.res.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdbScreen(adbViewModel: AdbViewModel = viewModel(), onBack: () -> Unit) {
    val currentStep by adbViewModel.currentStep.collectAsState()

    LaunchedEffect(Unit) {
        adbViewModel.resetState()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.adb_settings_title)) },
                navigationIcon = {
                    if (currentStep == AdbSetupStep.PREPARATION || currentStep == AdbSetupStep.FINISHED) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.exit_button_description))
                        }
                    } else {
                        IconButton(onClick = { adbViewModel.returnToPreparation() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back_button_content_description))
                        }
                    }
                }
            )
        }
    ) { paddingValues ->
        Box(modifier = Modifier.padding(paddingValues)) {
            when (currentStep) {
                AdbSetupStep.PREPARATION -> PreparationStep(adbViewModel)
                AdbSetupStep.PAIRING_SCAN -> PairingStep(adbViewModel, paddingValues)
                AdbSetupStep.CONNECTION -> ConnectStep(adbViewModel, paddingValues)
                AdbSetupStep.INSTALL_AND_GRANT -> InstallStep(adbViewModel, paddingValues)
                AdbSetupStep.FINISHED -> FinishedStep(adbViewModel, onBack)
            }
        }
    }
}

@Composable
fun PreparationStep(adbViewModel: AdbViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(stringResource(R.string.adb_connection_title), style = MaterialTheme.typography.headlineMedium)
        Text(
            stringResource(R.string.adb_connection_description),
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(16.dp))

        InstructionText(
            stringResource(R.string.new_connection_instruction),
            textAlign = TextAlign.Center
        )
        Button(
            onClick = { adbViewModel.startNewConnection() },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.new_connection_button))
        }

        Spacer(modifier = Modifier.height(16.dp))

        InstructionText(
            stringResource(R.string.direct_connection_instruction),
            textAlign = TextAlign.Center
        )
        Button(
            onClick = { adbViewModel.startDirectConnection() },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.direct_connection_button))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PairingStep(adbViewModel: AdbViewModel, paddingValues: PaddingValues) { // Added paddingValues parameter
    val ipAddress by adbViewModel.ipAddress.collectAsState()
    val port by adbViewModel.port.collectAsState()
    val pairingCode by adbViewModel.pairingCode.collectAsState()
    val isScanning by adbViewModel.isScanning.collectAsState()
    val isLoading by adbViewModel.isLoading.collectAsState()
    val operationStatus by adbViewModel.operationStatus.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        adbViewModel.clearStatus()
    }

    LaunchedEffect(operationStatus) {
        operationStatus?.let {
            if (!it.contains("успешно")) {
                snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Short)
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding -> // Renamed padding to innerPadding
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues) // Used paddingValues here
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(stringResource(R.string.pairing_step_1_title), style = MaterialTheme.typography.headlineMedium)
            InstructionText(stringResource(R.string.pairing_step_1_instruction))

            if (isScanning || isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = ipAddress,
                    onValueChange = adbViewModel::onIpAddressChanged,
                    label = { Text(stringResource(R.string.ip_address_label)) },
                    modifier = Modifier.weight(2f),
                    readOnly = isScanning || isLoading
                )
                OutlinedTextField(
                    value = port,
                    onValueChange = adbViewModel::onPortChanged,
                    label = { Text(stringResource(R.string.port_label)) },
                    modifier = Modifier.weight(1f),
                    readOnly = isScanning || isLoading
                )
            }

            Button(
                onClick = { adbViewModel.startPairingScan() },
                enabled = !isScanning && !isLoading,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.scan_for_pairing_button))
            }

            InstructionText(stringResource(R.string.enter_pairing_code_instruction))

            OutlinedTextField(
                value = pairingCode,
                onValueChange = adbViewModel::onPairingCodeChanged,
                label = { Text(stringResource(R.string.pairing_code_label)) },
                modifier = Modifier.fillMaxWidth(),
                readOnly = isScanning || isLoading
            )

            Spacer(modifier = Modifier.weight(1f))

            Button(
                onClick = { adbViewModel.attemptPairing() },
                enabled = !isScanning && !isLoading && ipAddress.isNotBlank() && port.isNotBlank() && pairingCode.length == 6,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.perform_pairing_button))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectStep(adbViewModel: AdbViewModel, paddingValues: PaddingValues) { // Added paddingValues parameter
    val ipAddress by adbViewModel.ipAddress.collectAsState()
    val port by adbViewModel.port.collectAsState()
    val isLoading by adbViewModel.isLoading.collectAsState()
    val operationStatus by adbViewModel.operationStatus.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        adbViewModel.clearStatus()
    }

    LaunchedEffect(operationStatus) {
        operationStatus?.let {
            if (!it.contains("успешно")) {
                snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Short)
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding -> // Renamed padding to innerPadding
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues) // Used paddingValues here
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(stringResource(R.string.connection_step_2_title), style = MaterialTheme.typography.headlineMedium)
            InstructionText(stringResource(R.string.connection_step_2_instruction_1), fontWeight = FontWeight.Bold)
            InstructionText(stringResource(R.string.connection_step_2_instruction_2))

            if (isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = ipAddress,
                    onValueChange = adbViewModel::onIpAddressChanged,
                    label = { Text(stringResource(R.string.ip_address_label)) },
                    modifier = Modifier.weight(2f),
                    readOnly = isLoading
                )
                OutlinedTextField(
                    value = port,
                    onValueChange = adbViewModel::onPortChanged,
                    label = { Text(stringResource(R.string.port_label)) },
                    modifier = Modifier.weight(1f),
                    readOnly = isLoading
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            Button(
                onClick = { adbViewModel.attemptConnection() },
                enabled = !isLoading && ipAddress.isNotBlank() && port.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.connect_button))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InstallStep(adbViewModel: AdbViewModel, paddingValues: PaddingValues) { // Added paddingValues parameter
    val isLoading by adbViewModel.isLoading.collectAsState()
    val installProgress by adbViewModel.installProgress.collectAsState()
    val operationStatus by adbViewModel.operationStatus.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    val assetName = "wear-release.apk"
    val packageName = "com.serhio.wearload"

    LaunchedEffect(Unit) {
        adbViewModel.clearStatus()
    }

    LaunchedEffect(operationStatus) {
        operationStatus?.let {
            if (!it.contains("успешно") && !it.contains("...")) {
                snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Long)
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding -> // Renamed padding to innerPadding
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues) // Used paddingValues here
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(stringResource(R.string.install_step_3_title), style = MaterialTheme.typography.headlineMedium)

            InstructionText(stringResource(R.string.install_step_3_instruction_1))

            if (isLoading) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(vertical = 16.dp)) {
                    if (operationStatus?.contains("Установка") == true) {
                        LinearProgressIndicator(
                            progress = { installProgress },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(text = stringResource(R.string.installation_progress_text).plus((installProgress * 100).toInt()).plus("%"))
                    } else {
                        CircularProgressIndicator()
                    }
                    operationStatus?.let {
                        Text(
                            text = it,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
            } else {
                InstructionText(stringResource(R.string.install_step_3_instruction_2), fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.weight(1f))

            Button(
                onClick = { adbViewModel.attemptInstallAndGrantPermission(assetName, packageName) },
                enabled = !isLoading,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.install_and_setup_button))
            }
        }
    }
}

@Composable
fun FinishedStep(adbViewModel: AdbViewModel, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(stringResource(R.string.setup_finished_title), style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(16.dp))
        Text(stringResource(R.string.setup_finished_description), textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(32.dp))
        Button(onClick = {
            scope.launch {
                adbViewModel.resetState()
                onBack()
            }
        }) {
            Text(stringResource(R.string.finish_button))
        }
    }
}


@Composable
fun InstructionText(text: String, fontWeight: FontWeight = FontWeight.Normal, textAlign: TextAlign? = null) {
    Text(text, fontWeight = fontWeight, fontSize = 15.sp, lineHeight = 22.sp, textAlign = textAlign)
}