package com.example.docscanner

import android.graphics.Bitmap
import android.graphics.PointF
import android.util.Log
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.MatOfInt
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

object DocumentScanner {

    private const val TAG = "DocumentScanner"

    /**
     * Detects 4 document corner points from a [Bitmap] frame.
     * Returns normalized coordinates (0.0 .. 1.0) or null if no valid document is detected.
     */
    fun detectDocumentCorners(bitmap: Bitmap?): Array<PointF>? {
        if (bitmap == null || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return null
        }

        var src: Mat? = null
        var srcSmall: Mat? = null
        var gray: Mat? = null
        var clahe: Mat? = null
        var blur: Mat? = null
        var edgesCanny: Mat? = null
        var edgesAdaptive: Mat? = null
        var combinedEdges: Mat? = null
        var hierarchy: Mat? = null

        try {
            src = Mat()
            Utils.bitmapToMat(bitmap, src)

            val width = src.cols().toDouble()
            val height = src.rows().toDouble()
            if (width <= 0 || height <= 0) return null

            // Downscale to ~600px for optimal speed & detail
            val targetSize = 600.0
            val scale = if (width > height) targetSize / width else targetSize / height
            val smallWidth = (width * scale).toInt().coerceAtLeast(1)
            val smallHeight = (height * scale).toInt().coerceAtLeast(1)

            srcSmall = Mat()
            Imgproc.resize(src, srcSmall, Size(smallWidth.toDouble(), smallHeight.toDouble()))

            // 1. Grayscale
            gray = Mat()
            Imgproc.cvtColor(srcSmall, gray, Imgproc.COLOR_RGBA2GRAY)

            // 2. CLAHE: normalize local contrast before anything else.
            //    This is the key improvement for low-contrast scenes (white paper on beige table,
            //    dark background, shadows, etc.). clipLimit=3 and 8x8 tiles are a good balance.
            clahe = Mat()
            val claheProcessor = Imgproc.createCLAHE(3.0, Size(8.0, 8.0))
            claheProcessor.apply(gray, clahe)

            // 3. Bilateral Filter to preserve edges while smoothing internal text/texture
            blur = Mat()
            Imgproc.bilateralFilter(clahe, blur, 9, 75.0, 75.0)

            // 4. Auto-Canny: calculate thresholds from the image's actual pixel median
            //    instead of hardcoded values. Adapts automatically to scene brightness.
            val sigma = 0.33
            val median = computeMedian(blur)
            val lowerThresh = ((1.0 - sigma) * median).coerceIn(0.0, 255.0)
            val upperThresh = ((1.0 + sigma) * median).coerceIn(0.0, 255.0)
            edgesCanny = Mat()
            Imgproc.Canny(blur, edgesCanny, lowerThresh, upperThresh)

            // 5. Adaptive Threshold edge map: responds to local illumination changes
            //    (better than Otsu's global threshold in uneven lighting).
            edgesAdaptive = Mat()
            Imgproc.adaptiveThreshold(
                blur, edgesAdaptive, 255.0,
                Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C,
                Imgproc.THRESH_BINARY_INV,
                11, 2.0
            )
            Imgproc.Canny(edgesAdaptive, edgesAdaptive, lowerThresh, upperThresh)

            // Combine both edge maps
            combinedEdges = Mat()
            Core.bitwise_or(edgesCanny, edgesAdaptive, combinedEdges)

            // Morphological Closing: connect broken edge segments, then a Dilate
            // pass to thicken weak edges so contour finding is more reliable.
            val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
            Imgproc.morphologyEx(combinedEdges, combinedEdges, Imgproc.MORPH_CLOSE, kernel)
            Imgproc.dilate(combinedEdges, combinedEdges, kernel)

            // 4. Find Contours
            val contours = ArrayList<MatOfPoint>()
            hierarchy = Mat()
            Imgproc.findContours(combinedEdges, contours, hierarchy, Imgproc.RETR_LIST, Imgproc.CHAIN_APPROX_SIMPLE)

            // Sort by area descending
            contours.sortByDescending { Imgproc.contourArea(it) }

            val totalFrameArea = smallWidth * smallHeight
            val minDocArea = totalFrameArea * 0.05 // Minimum 5% of screen area

            for (contour in contours) {
                val area = Imgproc.contourArea(contour)
                if (area < minDocArea) continue

                // Compute Convex Hull first to clean up boundary noise
                val hullInt = MatOfInt()
                Imgproc.convexHull(contour, hullInt)
                val contourArray = contour.toArray()
                val hullPoints = hullInt.toArray().map { contourArray[it] }.toTypedArray()

                val hull2f = MatOfPoint2f(*hullPoints)
                val peri = Imgproc.arcLength(hull2f, true)

                // Try varying epsilon values to find clean 4 corners
                for (epsFactor in listOf(0.015, 0.02, 0.03, 0.04, 0.05)) {
                    val approx = MatOfPoint2f()
                    Imgproc.approxPolyDP(hull2f, approx, epsFactor * peri, true)
                    val pointsArray = approx.toArray()

                    if (pointsArray.size == 4 && Imgproc.isContourConvex(MatOfPoint(*pointsArray))) {
                        val ordered = orderPoints(pointsArray)
                        if (isValidDocument(ordered, gray, smallWidth, smallHeight)) {
                            return arrayOf(
                                PointF((ordered[0].x / smallWidth).toFloat().coerceIn(0f, 1f), (ordered[0].y / smallHeight).toFloat().coerceIn(0f, 1f)),
                                PointF((ordered[1].x / smallWidth).toFloat().coerceIn(0f, 1f), (ordered[1].y / smallHeight).toFloat().coerceIn(0f, 1f)),
                                PointF((ordered[2].x / smallWidth).toFloat().coerceIn(0f, 1f), (ordered[2].y / smallHeight).toFloat().coerceIn(0f, 1f)),
                                PointF((ordered[3].x / smallWidth).toFloat().coerceIn(0f, 1f), (ordered[3].y / smallHeight).toFloat().coerceIn(0f, 1f))
                            )
                        }
                    }
                }
            }

            return null
        } catch (e: Exception) {
            Log.e(TAG, "Error detectando esquinas de documento", e)
            return null
        } finally {
            src?.release()
            srcSmall?.release()
            gray?.release()
            clahe?.release()
            blur?.release()
            edgesCanny?.release()
            edgesAdaptive?.release()
            combinedEdges?.release()
            hierarchy?.release()
        }
    }

    /**
     * Processes full-resolution [Bitmap] to crop and perspective warp the document.
     */
    fun processDocument(bitmap: Bitmap, normalizedCorners: Array<PointF>? = null): Bitmap {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return bitmap

        val corners = normalizedCorners ?: detectDocumentCorners(bitmap)
        if (corners == null || corners.size < 4) {
            return bitmap
        }

        var srcFull: Mat? = null
        var srcMat: MatOfPoint2f? = null
        var dstMat: MatOfPoint2f? = null
        var perspectiveTransform: Mat? = null
        var warpedFull: Mat? = null

        try {
            srcFull = Mat()
            Utils.bitmapToMat(bitmap, srcFull)

            val fullWidth = srcFull.cols().toDouble()
            val fullHeight = srcFull.rows().toDouble()

            val tl = Point(corners[0].x * fullWidth, corners[0].y * fullHeight)
            val tr = Point(corners[1].x * fullWidth, corners[1].y * fullHeight)
            val br = Point(corners[2].x * fullWidth, corners[2].y * fullHeight)
            val bl = Point(corners[3].x * fullWidth, corners[3].y * fullHeight)

            val widthA = hypot(br.x - bl.x, br.y - bl.y)
            val widthB = hypot(tr.x - tl.x, tr.y - tl.y)
            val maxWidth = max(widthA, widthB).toInt().coerceAtLeast(100)

            val heightA = hypot(tr.x - br.x, tr.y - br.y)
            val heightB = hypot(tl.x - bl.x, tl.y - bl.y)
            val maxHeight = max(heightA, heightB).toInt().coerceAtLeast(100)

            srcMat = MatOfPoint2f(tl, tr, br, bl)
            dstMat = MatOfPoint2f(
                Point(0.0, 0.0),
                Point((maxWidth - 1).toDouble(), 0.0),
                Point((maxWidth - 1).toDouble(), (maxHeight - 1).toDouble()),
                Point(0.0, (maxHeight - 1).toDouble())
            )

            perspectiveTransform = Imgproc.getPerspectiveTransform(srcMat, dstMat)
            warpedFull = Mat()
            Imgproc.warpPerspective(
                srcFull,
                warpedFull,
                perspectiveTransform,
                Size(maxWidth.toDouble(), maxHeight.toDouble())
            )

            val outputBitmap = Bitmap.createBitmap(maxWidth, maxHeight, Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(warpedFull, outputBitmap)
            return outputBitmap
        } catch (e: Exception) {
            Log.e(TAG, "Error recortando documento", e)
            return bitmap
        } finally {
            srcFull?.release()
            srcMat?.release()
            dstMat?.release()
            perspectiveTransform?.release()
            warpedFull?.release()
        }
    }

    private fun isValidDocument(
        pts: Array<Point>,
        gray: Mat,
        smallWidth: Int,
        smallHeight: Int
    ): Boolean {
        // 1. Internal Angles (Phase 1 Improvement)
        // Documents should be roughly rectangular. We use a tighter range (65-115 degrees)
        // to filter out highly skewed quadrilaterals that aren't documents.
        for (i in 0..3) {
            val p1 = pts[i]
            val p2 = pts[(i + 1) % 4]
            val p3 = pts[(i + 2) % 4]
            val angle = getAngle(p1, p2, p3)
            if (angle < 65.0 || angle > 115.0) return false
        }

        // 2. Aspect Ratio & Parallelism (Phase 1.1)
        // We measure the lengths of the four sides.
        val w1 = hypot(pts[0].x - pts[1].x, pts[0].y - pts[1].y) // top
        val w2 = hypot(pts[2].x - pts[3].x, pts[2].y - pts[3].y) // bottom
        val h1 = hypot(pts[0].x - pts[3].x, pts[0].y - pts[3].y) // left
        val h2 = hypot(pts[1].x - pts[2].x, pts[1].y - pts[2].y) // right
        
        val maxWidth = max(w1, w2)
        val maxHeight = max(h1, h2)
        if (maxWidth <= 0 || maxHeight <= 0) return false

        // Parallelism: Opposite sides shouldn't differ by more than 30% in length
        if (abs(w1 - w2) / maxWidth > 0.3) return false
        if (abs(h1 - h2) / maxHeight > 0.3) return false

        val ratio = if (maxWidth > maxHeight) maxWidth / maxHeight else maxHeight / maxWidth
        // Reject squares (ratio < 1.05) or very thin objects (up to 4.4 for long documents)
        if (ratio < 1.05 || ratio > 4.4) return false

        // 3. Centrality (Phase 1.3)
        // The center of the document should be relatively close to the screen center.
        val centerX = (pts[0].x + pts[1].x + pts[2].x + pts[3].x) / 4.0
        val centerY = (pts[0].y + pts[1].y + pts[2].y + pts[3].y) / 4.0
        val distToCenter = hypot(centerX - smallWidth / 2.0, centerY - smallHeight / 2.0)
        val maxDist = hypot(smallWidth / 2.0, smallHeight / 2.0)
        
        // Forced centrality: must be within 35% of the center distance
        if (distToCenter > maxDist * 0.35) return false

        // 4. Color & Texture Analysis (Phase 2)
        // We check if the interior of the detected polygon looks like a document.
        // We use the original grayscale (gray) instead of clahe to get real luminosity.
        val mask = Mat.zeros(gray.size(), CvType.CV_8UC1)
        val contour = MatOfPoint(*pts)
        Imgproc.drawContours(mask, listOf(contour), -1, Scalar(255.0), -1)

        val mean = MatOfDouble()
        val stddev = MatOfDouble()
        Core.meanStdDev(gray, mean, stddev, mask)
        
        val avgBrightness = mean.get(0, 0)[0]
        val stdDeviation = stddev.get(0, 0)[0]

        // Clean up resources immediately
        mask.release()
        contour.release()
        mean.release()
        stddev.release()

        // White paper detection:
        // - avgBrightness: Usually > 120-130. We use 110 to allow for some shadows.
        // - stdDeviation: Low for plain paper, high for keyboards/busy backgrounds (> 60-70).
        if (avgBrightness < 110.0) return false // Ignores dark objects like black keyboards
        if (stdDeviation > 65.0) return false  // Ignores objects with too much texture/detail

        return true
    }

    private fun getAngle(p1: Point, p2: Point, p3: Point): Double {
        val dx1 = p1.x - p2.x
        val dy1 = p1.y - p2.y
        val dx2 = p3.x - p2.x
        val dy2 = p3.y - p2.y
        val angle1 = atan2(dy1, dx1)
        val angle2 = atan2(dy2, dx2)
        var diff = abs(Math.toDegrees(angle1 - angle2))
        if (diff > 180.0) diff = 360.0 - diff
        return diff
    }

    private fun orderPoints(pts: Array<Point>): Array<Point> {
        val ordered = Array(4) { Point() }

        val sums = pts.map { it.x + it.y }
        ordered[0] = pts[sums.indexOfMin()] // Top-Left
        ordered[2] = pts[sums.indexOfMax()] // Bottom-Right

        val diffs = pts.map { it.y - it.x }
        ordered[1] = pts[diffs.indexOfMin()] // Top-Right
        ordered[3] = pts[diffs.indexOfMax()] // Bottom-Left

        return ordered
    }

    private fun List<Double>.indexOfMin(): Int = this.indices.minByOrNull { this[it] } ?: 0
    private fun List<Double>.indexOfMax(): Int = this.indices.maxByOrNull { this[it] } ?: 0

    /**
     * Computes the median pixel intensity of a grayscale [Mat] using its histogram.
     * Used to derive automatic Canny thresholds that adapt to the actual brightness of the scene.
     */
    private fun computeMedian(gray: Mat): Double {
        val hist = Mat()
        val channels = org.opencv.core.MatOfInt(0)
        val histSize = org.opencv.core.MatOfInt(256)
        val ranges = org.opencv.core.MatOfFloat(0f, 256f)
        Imgproc.calcHist(listOf(gray), channels, Mat(), hist, histSize, ranges)

        val totalPixels = gray.rows() * gray.cols()
        val halfTotal = totalPixels / 2.0

        var cumulative = 0.0
        for (i in 0 until 256) {
            cumulative += hist.get(i, 0)[0]
            if (cumulative >= halfTotal) {
                channels.release()
                histSize.release()
                ranges.release()
                hist.release()
                return i.toDouble()
            }
        }

        channels.release()
        histSize.release()
        ranges.release()
        hist.release()
        return 127.0 // fallback
    }
}
