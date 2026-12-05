package com.receiptmgr.app.presentation.widget.ui

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.receiptmgr.app.MainActivity
import com.receiptmgr.app.R
import com.receiptmgr.app.domain.widget.CarrierWidgetSnapshot
import com.receiptmgr.app.presentation.widget.layout.WidgetLayoutSpec
import com.receiptmgr.app.presentation.widget.theme.WidgetTheme

/**
 * 桌面載具條碼小工具頂層 UI 組件。
 * 完全無狀態，僅依據 [CarrierWidgetSnapshot]、[WidgetLayoutSpec] 與預先渲染的條碼點陣圖進行繪製。
 */
@Composable
fun CarrierBarcodeWidgetContent(
    snapshot: CarrierWidgetSnapshot,
    spec: WidgetLayoutSpec,
    barcodeBitmap: Bitmap?
) {
    CarrierCardContainer(spec = spec) {
        when (snapshot) {
            is CarrierWidgetSnapshot.Ready -> {
                ReadyBarcodeContent(
                    barcode = snapshot.barcode,
                    spec = spec,
                    barcodeBitmap = barcodeBitmap
                )
            }

            is CarrierWidgetSnapshot.Unauthenticated -> {
                UnauthenticatedWidgetContent(spec = spec)
            }
        }
    }
}

@Composable
private fun CarrierCardContainer(
    spec: WidgetLayoutSpec,
    content: @Composable () -> Unit
) {
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ImageProvider(R.drawable.widget_card_bg))
            .cornerRadius(spec.cornerRadius)
            .clickable(actionStartActivity<MainActivity>())
            .padding(
                horizontal = spec.horizontalPadding,
                vertical = spec.verticalPadding
            ),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun ReadyBarcodeContent(
    barcode: String,
    spec: WidgetLayoutSpec,
    barcodeBitmap: Bitmap?
) {
    Column(
        modifier = GlanceModifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (spec.showHeaderRow) {
            CarrierHeaderRow(spec = spec)
            Spacer(modifier = GlanceModifier.height(spec.headerToBarcodeGap))
        }

        BarcodeStage(
            spec = spec,
            barcodeBitmap = barcodeBitmap
        )

        Spacer(modifier = GlanceModifier.height(spec.barcodeToFooterGap))

        if (spec.useCompactFooter) {
            CompactBottomRow(barcode = barcode, spec = spec)
        } else {
            CarrierCodeFooter(barcode = barcode, spec = spec)
        }
    }
}

@Composable
private fun CarrierHeaderRow(spec: WidgetLayoutSpec) {
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            provider = ImageProvider(R.drawable.widget_dot),
            contentDescription = null,
            modifier = GlanceModifier.size(spec.dotSize)
        )
        Spacer(modifier = GlanceModifier.width(spec.dotToTitleGap))
        Text(
            text = "手機條碼載具",
            style = TextStyle(
                color = WidgetTheme.textPrimary,
                fontSize = spec.titleFontSize,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
        if (spec.showBrandBadge) {
            Spacer(modifier = GlanceModifier.defaultWeight())
            Text(
                text = "E-INVOICE",
                style = TextStyle(
                    color = WidgetTheme.textSecondary,
                    fontSize = spec.brandFontSize,
                    fontWeight = FontWeight.Medium
                ),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun BarcodeStage(
    spec: WidgetLayoutSpec,
    barcodeBitmap: Bitmap?
) {
    Box(
        modifier = GlanceModifier
            .fillMaxWidth()
            .height(spec.barcodeHeight)
            .background(ImageProvider(R.drawable.widget_barcode_plate_bg))
            .cornerRadius(spec.barcodePlateCornerRadius)
            .padding(
                horizontal = spec.barcodePlatePaddingHorizontal,
                vertical = spec.barcodePlatePaddingVertical
            ),
        contentAlignment = Alignment.Center
    ) {
        if (barcodeBitmap != null) {
            Image(
                provider = ImageProvider(barcodeBitmap),
                contentDescription = "手機條碼載具條碼",
                modifier = GlanceModifier.fillMaxSize(),
                contentScale = ContentScale.FillBounds
            )
        }
    }
}

@Composable
private fun CarrierCodeFooter(
    barcode: String,
    spec: WidgetLayoutSpec
) {
    Text(
        text = barcode,
        modifier = GlanceModifier.fillMaxWidth(),
        style = TextStyle(
            color = WidgetTheme.textPrimary,
            fontSize = spec.codeFontSize,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        ),
        maxLines = 1
    )
}

@Composable
private fun CompactBottomRow(
    barcode: String,
    spec: WidgetLayoutSpec
) {
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            provider = ImageProvider(R.drawable.widget_dot),
            contentDescription = null,
            modifier = GlanceModifier.size(spec.dotSize)
        )
        Spacer(modifier = GlanceModifier.width(spec.dotToTitleGap))
        Text(
            text = "手機條碼載具",
            style = TextStyle(
                color = WidgetTheme.textSecondary,
                fontSize = spec.titleFontSize,
                fontWeight = FontWeight.Medium
            ),
            maxLines = 1
        )
        Spacer(modifier = GlanceModifier.defaultWeight())
        Text(
            text = barcode,
            style = TextStyle(
                color = WidgetTheme.textPrimary,
                fontSize = spec.codeFontSize,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun UnauthenticatedWidgetContent(spec: WidgetLayoutSpec) {
    Column(
        modifier = GlanceModifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!spec.useCompactFooter) {
            Box(
                modifier = GlanceModifier
                    .size(38.dp)
                    .background(ImageProvider(R.drawable.widget_unauth_badge_bg)),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_barcode_mark),
                    contentDescription = null,
                    modifier = GlanceModifier.size(18.dp)
                )
            }
            Spacer(modifier = GlanceModifier.height(10.dp))
        }

        Text(
            text = "尚未綁定載具",
            style = TextStyle(
                color = WidgetTheme.textPrimary,
                fontSize = spec.titleFontSize,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            ),
            maxLines = 1
        )
        Spacer(modifier = GlanceModifier.height(4.dp))
        Text(
            text = "點擊開啟 App 登入綁定手機條碼",
            style = TextStyle(
                color = WidgetTheme.textSecondary,
                fontSize = spec.brandFontSize,
                fontWeight = FontWeight.Normal,
                textAlign = TextAlign.Center
            ),
            maxLines = 1
        )
    }
}
