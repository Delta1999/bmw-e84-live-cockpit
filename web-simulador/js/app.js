/* ==========================================================================
   BMW E84 DIGITAL DASHBOARD MAIN APPLICATION CONTROLLER
   ========================================================================== */

document.addEventListener('DOMContentLoaded', () => {
    // 1. Initialize Canvas Gauges
    const speedometer = new BMWGauge('speedometerCanvas', {
        minVal: 0,
        maxVal: 260,
        step: 20,
        subStep: 5,
        unit: 'KM/H',
        title: 'SPEED'
    });

    const tachometer = new BMWGauge('tachometerCanvas', {
        minVal: 0,
        maxVal: 7000,
        step: 1000,
        subStep: 250,
        unit: 'RPM',
        title: 'TACHO'
    });

    const hpGauge = new MiniArcGauge('hpGaugeCanvas', { maxVal: 300 });
    const tqGauge = new MiniArcGauge('tqGaugeCanvas', { maxVal: 500 });

    // 2. State & Telemetry Storage
    const telemetry = {
        speed: 85,
        rpm: 2800,
        coolantTemp: 88,
        oilTemp: 95,
        fuelPercent: 75,
        fuelRange: 680,
        gear: 'D',
        boost: 1.25,
        hp: 177,
        tq: 380,
        battery: 14.2,
        outsideTemp: 24.5,
        telltales: {
            indLeft: false,
            indRight: false,
            indHighBeam: false,
            indEngineCheck: false,
            doorFL: false,
            doorBoot: false
        }
    };

    // 3. CAN Protocol Driver Instance
    const canDriver = new BMWCANProtocol(
        (data) => onCANDataReceived(data),
        (msg, type) => appendCANLog(msg, type)
    );

    // 4. Update UI Elements from Telemetry State
    function renderUI() {
        // Gauges
        speedometer.setValue(telemetry.speed);
        tachometer.setValue(telemetry.rpm);
        hpGauge.setValue(telemetry.hp);
        tqGauge.setValue(telemetry.tq);

        // Digital Center Text
        document.getElementById('digitalSpeed').innerText = Math.round(telemetry.speed);
        document.getElementById('gearBadge').innerText = telemetry.gear;
        document.getElementById('dynoHP').innerText = Math.round(telemetry.hp);
        document.getElementById('dynoTQ').innerText = Math.round(telemetry.tq);
        
        // Temperatures & Fuel
        document.getElementById('coolantTempText').innerText = `${telemetry.coolantTemp} °C`;
        document.getElementById('oilTempText').innerText = `${telemetry.oilTemp} °C`;
        document.getElementById('oilTempReadout').innerText = `${telemetry.oilTemp} °C`;
        document.getElementById('fuelRangeReadout').innerText = `${telemetry.fuelRange} KM`;
        document.getElementById('fuelBarFill').style.width = `${telemetry.fuelPercent}%`;
        document.getElementById('oilTempFill').style.width = `${Math.min((telemetry.oilTemp / 150) * 100, 100)}%`;
        
        // Boost
        document.getElementById('boostText').innerText = `${telemetry.boost.toFixed(2)} BAR`;
        document.getElementById('boostFill').style.width = `${Math.min((telemetry.boost / 2.5) * 100, 100)}%`;

        // Shift Lights Logic
        updateShiftLights(telemetry.rpm);

        // Clock Update
        const now = new Date();
        document.getElementById('clockDisplay').innerText = now.toTimeString().substring(0, 5);
    }

    // Shift Light Bar Logic
    function updateShiftLights(rpm) {
        const leds = document.querySelectorAll('.shift-light-bar .led');
        leds.forEach(led => led.classList.remove('active'));

        if (rpm > 3500) leds[0].classList.add('active');
        if (rpm > 4000) leds[1].classList.add('active');
        if (rpm > 4500) leds[2].classList.add('active');
        if (rpm > 5000) leds[3].classList.add('active');
        if (rpm > 5500) leds[4].classList.add('active');
        if (rpm > 6000) leds[5].classList.add('active');
        if (rpm > 6300) leds[6].classList.add('active');
        if (rpm > 6600) leds[7].classList.add('active');
    }

    // Handle Incoming Decoded CAN Data
    function onCANDataReceived(data) {
        if (data.speed !== undefined) telemetry.speed = data.speed;
        if (data.rpm !== undefined) telemetry.rpm = data.rpm;
        if (data.coolantTemp !== undefined) telemetry.coolantTemp = data.coolantTemp;
        if (data.oilTemp !== undefined) telemetry.oilTemp = data.oilTemp;
        if (data.fuelPercent !== undefined) {
            telemetry.fuelPercent = data.fuelPercent;
            telemetry.fuelRange = data.fuelRange || Math.round(data.fuelPercent * 8);
        }
        if (data.gear !== undefined) telemetry.gear = data.gear;

        // Telltales
        if (data.indLeft !== undefined) toggleIndicator('indLeft', data.indLeft);
        if (data.indRight !== undefined) toggleIndicator('indRight', data.indRight);
        if (data.highBeam !== undefined) toggleIndicator('indHighBeam', data.highBeam);

        renderUI();
    }

    // 5. Demo Simulation Loop (Runs when in Simulation mode)
    let simAngle = 0;
    function runSimulationLoop() {
        if (canDriver.activeSource === 'sim') {
            simAngle += 0.03;
            // Oscillate speed between 60 and 190 km/h
            telemetry.speed = 125 + Math.sin(simAngle) * 65;
            // Oscillate RPM between 1500 and 5400
            telemetry.rpm = 3450 + Math.sin(simAngle * 1.5) * 1950;
            // Dyno HP & Torque scaling with RPM
            telemetry.hp = Math.round((telemetry.rpm / 7000) * 177 * (0.8 + Math.random() * 0.2));
            telemetry.tq = Math.round(Math.sin(simAngle) * 100 + 320);
            telemetry.boost = (telemetry.rpm / 7000) * 1.8 + 0.2;

            renderUI();
        }
        requestAnimationFrame(runSimulationLoop);
    }
    runSimulationLoop();

    // 6. UI Interaction Handlers

    // Mode Selector Buttons
    document.querySelectorAll('.mode-btn').forEach(btn => {
        btn.addEventListener('click', (e) => {
            document.querySelectorAll('.mode-btn').forEach(b => b.classList.remove('active'));
            e.target.classList.add('active');

            const mode = e.target.getAttribute('data-mode');
            document.body.className = `theme-${mode}`;
            document.getElementById('driveModeText').innerText = mode.toUpperCase();
        });
    });

    // Center Display Tab Switcher
    window.switchCenterTab = function(tabName) {
        document.querySelectorAll('.tab-btn').forEach(b => b.classList.remove('active'));
        document.querySelectorAll('.tab-content').forEach(c => c.classList.remove('active'));

        const targetTab = document.getElementById(`tab${tabName.charAt(0).toUpperCase() + tabName.slice(1)}`);
        if (targetTab) {
            targetTab.classList.add('active');
            event.target.classList.add('active');
        }
    };

    // Parameterizer Drawer Toggle
    window.toggleParamDrawer = function() {
        const drawer = document.getElementById('paramDrawer');
        drawer.classList.toggle('open');
    };

    // Connection Control Buttons
    window.connectCANSource = async function() {
        const source = document.getElementById('connSourceSelect').value;
        const baud = document.getElementById('baudRateSelect').value;

        if (source === 'webserial') {
            const success = await canDriver.connectWebSerial(baud);
            if (success) setConnectionStatus(true, 'SERIAL: CONECTADO');
        } else if (source === 'websocket') {
            canDriver.connectWebSocket('ws://localhost:8765');
            setConnectionStatus(true, 'WS: CONECTADO');
        } else {
            canDriver.activeSource = 'sim';
            setConnectionStatus(false, 'CAN: SIMULADO');
        }
    };

    window.disconnectCANSource = function() {
        canDriver.disconnect();
        canDriver.activeSource = 'sim';
        setConnectionStatus(false, 'CAN: SIMULADO');
    };

    function setConnectionStatus(connected, text) {
        const badge = document.getElementById('connBadge');
        const connText = document.getElementById('connText');
        
        badge.className = `conn-badge ${connected ? 'status-connected' : 'status-disconnected'}`;
        connText.innerText = text;
    }

    // Send MCU Protocol Command
    window.sendMCUCommand = function(cmd) {
        canDriver.sendMCUCommand(cmd);

        document.querySelectorAll('.cmd-btn').forEach(btn => btn.classList.remove('active-cmd'));
        if (event && event.target) event.target.classList.add('active-cmd');

        if (cmd === 'SET@E84_X1') {
            document.getElementById('activeModelTag').innerText = 'BMW X1 (E84) · MCU JLY 1302';
        } else {
            document.getElementById('activeModelTag').innerText = `${cmd} · MCU JLY 1302`;
        }
    };

    // Simulation Slider Handlers
    window.updateSimData = function() {
        if (canDriver.activeSource !== 'sim') return;

        telemetry.speed = parseFloat(document.getElementById('simSpeed').value);
        telemetry.rpm = parseFloat(document.getElementById('simRPM').value);
        telemetry.oilTemp = parseFloat(document.getElementById('simOil').value);
        telemetry.fuelPercent = parseFloat(document.getElementById('simFuel').value);
        telemetry.gear = document.getElementById('simGear').value;

        document.getElementById('simSpeedVal').innerText = Math.round(telemetry.speed);
        document.getElementById('simRPMVal').innerText = Math.round(telemetry.rpm);
        document.getElementById('simOilVal').innerText = Math.round(telemetry.oilTemp);
        document.getElementById('simFuelVal').innerText = Math.round(telemetry.fuelPercent);

        renderUI();
    };

    // Telltale & Door Toggle Buttons
    window.toggleSimState = function(elementId) {
        const el = document.getElementById(elementId);
        if (el) {
            el.classList.toggle('active');
            el.classList.toggle('open');
        }
        if (event && event.target) {
            event.target.classList.toggle('active');
        }
    };

    function toggleIndicator(id, active) {
        const el = document.getElementById(id);
        if (el) {
            if (active) el.classList.add('active');
            else el.classList.remove('active');
        }
    }

    // Console Logger Helper
    function appendCANLog(msg, type = 'sys') {
        const box = document.getElementById('canLogBox');
        if (!box) return;

        const line = document.createElement('div');
        line.className = `log-line ${type}`;
        line.innerText = msg;

        box.appendChild(line);
        box.scrollTop = box.scrollHeight;
    }

    window.clearCANLog = function() {
        document.getElementById('canLogBox').innerHTML = '';
    };

    // Initial render
    renderUI();
});
