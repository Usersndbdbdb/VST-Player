import csv

def verify_and_plot():
    data = []
    try:
        with open('compressor_sweep.csv', 'r') as f:
            reader = csv.DictReader(f)
            for row in reader:
                data.append({
                    'in': float(row['Input_dBFS']),
                    'thresh': float(row['Threshold_dB']),
                    'ratio': float(row['Ratio']),
                    'knee': float(row['Knee_dB']),
                    'exp_out': float(row['Theoretical_Out_dBFS']),
                    'meas_out': float(row['Measured_Out_dBFS']),
                    'gr': float(row['Gain_Reduction_dB'])
                })
    except Exception as e:
        print(f"Error opening CSV file: {e}")
        return

    groups = {}
    for d in data:
        key = (d['ratio'], d['knee'])
        if key not in groups:
            groups[key] = []
        groups[key].append(d)

    print("========== COMPRESSOR MONOTONICITY VERIFICATION ==========")
    for (ratio, knee), items in groups.items():
        print(f"\nConfig Ratio={ratio:.1f}:1, Knee={knee:.1f}dB:")
        prev_gr = 0.0
        is_monotonic = True
        for item in items:
            gr = abs(item['gr'])
            if gr < prev_gr - 0.001:
                is_monotonic = False
                print(f"  NON-MONOTONIC at In={item['in']} dBFS: prev_GR={prev_gr:.2f} dB, current_GR={gr:.2f} dB")
            prev_gr = gr
            print(f"  In: {item['in']:5.1f} dBFS | MeasOut: {item['meas_out']:6.2f} dBFS | ExpOut: {item['exp_out']:6.2f} dBFS | GR: {item['gr']:6.2f} dB")

        print(f"  Monotonicity Result: {'PASSED (Monotonic)' if is_monotonic else 'FAILED'}")

if __name__ == '__main__':
    verify_and_plot()
