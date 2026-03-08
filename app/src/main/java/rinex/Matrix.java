package rinex;

/**
 * Minimal dense matrix class for least squares computations.
 * Supports the small matrices (typically 4x4 or 5x5) needed for GNSS positioning.
 */
public class Matrix {
    public final int rows, cols;
    public final double[][] data;

    public Matrix(int rows, int cols) {
        this.rows = rows;
        this.cols = cols;
        this.data = new double[rows][cols];
    }

    public Matrix(double[][] data) {
        this.rows = data.length;
        this.cols = data[0].length;
        this.data = data;
    }

    public double get(int r, int c) { return data[r][c]; }
    public void set(int r, int c, double v) { data[r][c] = v; }

    /**
     * Matrix transpose.
     */
    public Matrix transpose() {
        Matrix T = new Matrix(cols, rows);
        for (int i = 0; i < rows; i++)
            for (int j = 0; j < cols; j++)
                T.data[j][i] = data[i][j];
        return T;
    }

    /**
     * Matrix multiplication: this * B.
     */
    public Matrix multiply(Matrix B) {
        if (this.cols != B.rows)
            throw new IllegalArgumentException("Dimension mismatch: " + cols + " vs " + B.rows);
        Matrix C = new Matrix(this.rows, B.cols);
        for (int i = 0; i < this.rows; i++)
            for (int j = 0; j < B.cols; j++)
                for (int k = 0; k < this.cols; k++)
                    C.data[i][j] += this.data[i][k] * B.data[k][j];
        return C;
    }

    /**
     * Matrix-vector multiply: this * v.
     */
    public double[] multiplyVec(double[] v) {
        if (cols != v.length) throw new IllegalArgumentException("Dimension mismatch");
        double[] result = new double[rows];
        for (int i = 0; i < rows; i++)
            for (int j = 0; j < cols; j++)
                result[i] += data[i][j] * v[j];
        return result;
    }

    /**
     * Matrix inverse using Gauss-Jordan elimination with partial pivoting.
     * Only works for square matrices.
     */
    public Matrix inverse() {
        if (rows != cols) throw new IllegalArgumentException("Matrix must be square");
        int n = rows;

        // Augmented matrix [A | I]
        double[][] aug = new double[n][2 * n];
        for (int i = 0; i < n; i++) {
            System.arraycopy(data[i], 0, aug[i], 0, n);
            aug[i][n + i] = 1.0;
        }

        // Forward elimination with partial pivoting
        for (int col = 0; col < n; col++) {
            // Find pivot
            int maxRow = col;
            double maxVal = Math.abs(aug[col][col]);
            for (int row = col + 1; row < n; row++) {
                if (Math.abs(aug[row][col]) > maxVal) {
                    maxVal = Math.abs(aug[row][col]);
                    maxRow = row;
                }
            }
            // Swap rows
            double[] tmp = aug[col]; aug[col] = aug[maxRow]; aug[maxRow] = tmp;

            double pivot = aug[col][col];
            if (Math.abs(pivot) < 1e-20) throw new ArithmeticException("Singular matrix");

            // Scale pivot row
            for (int j = 0; j < 2 * n; j++) aug[col][j] /= pivot;

            // Eliminate column
            for (int row = 0; row < n; row++) {
                if (row == col) continue;
                double factor = aug[row][col];
                for (int j = 0; j < 2 * n; j++) aug[row][j] -= factor * aug[col][j];
            }
        }

        // Extract inverse
        Matrix inv = new Matrix(n, n);
        for (int i = 0; i < n; i++)
            System.arraycopy(aug[i], n, inv.data[i], 0, n);
        return inv;
    }

    /**
     * Create a column vector (n x 1 matrix) from array.
     */
    public static Matrix columnVector(double[] v) {
        Matrix m = new Matrix(v.length, 1);
        for (int i = 0; i < v.length; i++) m.data[i][0] = v[i];
        return m;
    }

    /**
     * Extract column vector as array.
     */
    public double[] toVector() {
        double[] v = new double[rows];
        for (int i = 0; i < rows; i++) v[i] = data[i][0];
        return v;
    }
}
