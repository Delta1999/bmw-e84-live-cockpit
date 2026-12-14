/* ==========================================================================
   BMW E84 DIGITAL CLUSTER CANVAS GAUGES ENGINE (60 FPS SMOOTH RENDER)
   ========================================================================== */

class BMWGauge {
    constructor(canvasId, options = {}) {
        this.canvas = document.getElementById(canvasId);
        this.ctx = this.canvas.getContext('2d');
        
        this.minVal = options.minVal || 0;
        this.maxVal = options.maxVal || 260;
        this.startAngle = options.startAngle || (135 * Math.PI / 180);
        this.endAngle = options.endAngle || (405 * Math.PI / 180);
        this.unit = options.unit || 'KM/H';
        this.step = options.step || 20;
        this.subStep = options.subStep || 5;
        this.title = options.title || '';
        
        this.currentValue = this.minVal;
        this.targetValue = this.minVal;
        this.animationSpeed = 0.15; // Smooth interpolation factor

        this.init();
    }

    init() {
        this.render();
    }

    setValue(val) {
        this.targetValue = Math.min(Math.max(val, this.minVal), this.maxVal);
    }

    update() {
        // Linear Interpolation (LERP) for liquid smooth needle motion
        this.currentValue += (this.targetValue - this.currentValue) * this.animationSpeed;
    }

    render() {
        this.update();

        const ctx = this.ctx;
        const width = this.canvas.width;
        const height = this.canvas.height;
        const cx = width / 2;
        const cy = height / 2;
        const radius = Math.min(cx, cy) - 25;

        ctx.clearRect(0, 0, width, height);

        // Fetch CSS Computed Theme Colors
        const computedStyle = getComputedStyle(document.body);
        const primaryColor = computedStyle.getPropertyValue('--accent-primary').trim() || '#00a8ff';
        const secondaryColor = computedStyle.getPropertyValue('--accent-secondary').trim() || '#ff2a4b';
        const ringColor = computedStyle.getPropertyValue('--gauge-ring').trim() || '#1a2336';
        const tickColor = computedStyle.getPropertyValue('--gauge-tick').trim() || '#4e6185';
        const needleColor = computedStyle.getPropertyValue('--gauge-needle').trim() || '#ff2a4b';

        // 1. Outer Dark Bezel Ring
        ctx.save();
        ctx.beginPath();
        ctx.arc(cx, cy, radius + 12, 0, Math.PI * 2);
        ctx.fillStyle = '#080c14';
        ctx.fill();
        ctx.lineWidth = 3;
        ctx.strokeStyle = ringColor;
        ctx.stroke();

        // 2. Arc Track Background
        ctx.beginPath();
        ctx.arc(cx, cy, radius, this.startAngle, this.endAngle);
        ctx.lineWidth = 14;
        ctx.strokeStyle = 'rgba(255, 255, 255, 0.05)';
        ctx.lineCap = 'round';
        ctx.stroke();

        // 3. Active Progress Gradient Arc
        const currentAngle = this.startAngle + ((this.currentValue - this.minVal) / (this.maxVal - this.minVal)) * (this.endAngle - this.startAngle);
        ctx.beginPath();
        ctx.arc(cx, cy, radius, this.startAngle, currentAngle);
        ctx.lineWidth = 14;
        const grad = ctx.createLinearGradient(0, 0, width, height);
        grad.addColorStop(0, primaryColor);
        grad.addColorStop(1, secondaryColor);
        ctx.strokeStyle = grad;
        ctx.shadowColor = primaryColor;
        ctx.shadowBlur = 12;
        ctx.lineCap = 'round';
        ctx.stroke();
        ctx.restore();

        // 4. Tick Marks & Numbers
        ctx.save();
        const totalTicks = (this.maxVal - this.minVal) / this.step;
        for (let i = 0; i <= totalTicks; i++) {
            const val = this.minVal + i * this.step;
            const angle = this.startAngle + (i / totalTicks) * (this.endAngle - this.startAngle);

            const isMajor = true;
            const tickLen = 14;
            const innerRadius = radius - tickLen;

            const x1 = cx + Math.cos(angle) * radius;
            const y1 = cy + Math.sin(angle) * radius;
            const x2 = cx + Math.cos(angle) * innerRadius;
            const y2 = cy + Math.sin(angle) * innerRadius;

            ctx.beginPath();
            ctx.moveTo(x1, y1);
            ctx.lineTo(x2, y2);
            ctx.lineWidth = 3;
            ctx.strokeStyle = (val <= this.currentValue) ? primaryColor : tickColor;
            ctx.stroke();

            // Label Text
            const textRadius = radius - 32;
            const tx = cx + Math.cos(angle) * textRadius;
            const ty = cy + Math.sin(angle) * textRadius;

            ctx.font = '700 15px Rajdhani, sans-serif';
            ctx.fillStyle = (val <= this.currentValue) ? '#ffffff' : '#7283a3';
            ctx.textAlign = 'center';
            ctx.textBaseline = 'middle';
            ctx.fillText(val.toString(), tx, ty);
        }

        // Sub-ticks
        const subTickCount = (this.maxVal - this.minVal) / this.subStep;
        for (let j = 0; j <= subTickCount; j++) {
            if (j % (this.step / this.subStep) === 0) continue; // Skip major ticks
            const angle = this.startAngle + (j / subTickCount) * (this.endAngle - this.startAngle);
            const x1 = cx + Math.cos(angle) * radius;
            const y1 = cy + Math.sin(angle) * radius;
            const x2 = cx + Math.cos(angle) * (radius - 8);
            const y2 = cy + Math.sin(angle) * (radius - 8);

            ctx.beginPath();
            ctx.moveTo(x1, y1);
            ctx.lineTo(x2, y2);
            ctx.lineWidth = 1.5;
            ctx.strokeStyle = 'rgba(255, 255, 255, 0.15)';
            ctx.stroke();
        }
        ctx.restore();

        // 5. BMW Needle & Hub Center Glow
        ctx.save();
        ctx.beginPath();
        ctx.moveTo(cx, cy);
        const needleX = cx + Math.cos(currentAngle) * (radius - 18);
        const needleY = cy + Math.sin(currentAngle) * (radius - 18);
        ctx.lineTo(needleX, needleY);
        ctx.lineWidth = 4;
        ctx.strokeStyle = needleColor;
        ctx.shadowColor = needleColor;
        ctx.shadowBlur = 18;
        ctx.stroke();

        // Needle Hub Circle
        ctx.beginPath();
        ctx.arc(cx, cy, 14, 0, Math.PI * 2);
        ctx.fillStyle = '#0a0f18';
        ctx.shadowBlur = 10;
        ctx.fill();
        ctx.lineWidth = 3;
        ctx.strokeStyle = needleColor;
        ctx.stroke();
        ctx.restore();

        // Loop animation
        requestAnimationFrame(() => this.render());
    }
}

// Simple Mini Arc Gauge for Dyno HP/Torque
class MiniArcGauge {
    constructor(canvasId, options = {}) {
        this.canvas = document.getElementById(canvasId);
        this.ctx = this.canvas.getContext('2d');
        this.maxVal = options.maxVal || 300;
        this.targetVal = 0;
        this.currVal = 0;
        this.render();
    }

    setValue(val) { this.targetVal = val; }

    render() {
        this.currVal += (this.targetVal - this.currVal) * 0.2;
        const ctx = this.ctx;
        const w = this.canvas.width;
        const h = this.canvas.height;
        const cx = w / 2;
        const cy = h / 2;
        const r = cx - 15;

        ctx.clearRect(0, 0, w, h);

        const start = 135 * Math.PI / 180;
        const end = 405 * Math.PI / 180;
        const curr = start + (this.currVal / this.maxVal) * (end - start);

        // Track
        ctx.beginPath();
        ctx.arc(cx, cy, r, start, end);
        ctx.lineWidth = 10;
        ctx.strokeStyle = 'rgba(255, 255, 255, 0.08)';
        ctx.stroke();

        // Progress
        ctx.beginPath();
        ctx.arc(cx, cy, r, start, curr);
        ctx.lineWidth = 10;
        ctx.strokeStyle = '#ff2a4b';
        ctx.shadowColor = '#ff2a4b';
        ctx.shadowBlur = 10;
        ctx.stroke();

        requestAnimationFrame(() => this.render());
    }
}
