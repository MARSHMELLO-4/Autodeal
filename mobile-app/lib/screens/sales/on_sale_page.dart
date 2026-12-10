import 'package:flutter/material.dart';
import 'package:shree_ganesh_autodeal_admin/components/ai_share_flow.dart';
import 'package:shree_ganesh_autodeal_admin/core/constants/api_constants.dart';
import 'package:shree_ganesh_autodeal_admin/core/constants/colors.dart';
import 'package:shree_ganesh_autodeal_admin/core/theme/app_theme.dart';
import 'package:shree_ganesh_autodeal_admin/dialogs/sale_price_dialog.dart';
import 'package:shree_ganesh_autodeal_admin/models/vehicle.dart';
import 'package:shree_ganesh_autodeal_admin/screens/inventory/vehicle_card.dart';
import 'package:shree_ganesh_autodeal_admin/screens/inventory/vehicle_details_bottomsheet.dart';
import 'package:shree_ganesh_autodeal_admin/services/api_client.dart';
import 'package:shree_ganesh_autodeal_admin/services/inventory_socket_service.dart';
import 'package:shree_ganesh_autodeal_admin/widgets/common_widgets.dart';

class OnSalePage extends StatefulWidget {
  const OnSalePage({required this.api, super.key});

  final ApiClient api;

  @override
  State<OnSalePage> createState() => _OnSalePageState();
}

class _OnSalePageState extends State<OnSalePage> {
  bool loading = true;
  String? error;
  List<Vehicle> vehicles = [];
  late final InventorySocketService _socket;

  @override
  void initState() {
    super.initState();
    _socket = InventorySocketService(baseUrl: ApiConstants.apiBaseUrl);
    _socket.connect((_, __) {
      if (mounted) load(silent: true);
    });
    load();
  }

  @override
  void dispose() {
    _socket.disconnect();
    super.dispose();
  }

  Future<void> load({bool silent = false}) async {
    if (!mounted) return;
    if (!silent) {
      setState(() {
        loading = true;
        error = null;
      });
    }
    try {
      final result = await widget.api.getVehicles(status: 'ALL');
      final onSale = result.where((v) => v.status != 'SOLD' && v.salePrice > 0).toList()
        ..sort((a, b) => a.salePrice.compareTo(b.salePrice));
      vehicles = onSale;
      error = null;
    } catch (err) {
      error = err.toString();
    }
    if (mounted) setState(() => loading = false);
  }

  @override
  Widget build(BuildContext context) {
    return RefreshIndicator(
      onRefresh: load,
      color: AppColors.maroon700,
      child: CustomScrollView(
        physics: const AlwaysScrollableScrollPhysics(parent: BouncingScrollPhysics()),
        slivers: [
          SliverPadding(
            padding: const EdgeInsets.fromLTRB(16, 16, 16, 8),
            sliver: SliverToBoxAdapter(child: _buildHeader(context)),
          ),
          ..._buildBody(),
        ],
      ),
    );
  }

  Widget _buildHeader(BuildContext context) {
    return Row(
      children: [
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                'On Sale',
                style: Theme.of(context).textTheme.headlineSmall?.copyWith(
                      fontWeight: FontWeight.w800,
                      letterSpacing: -0.4,
                    ),
              ),
              const SizedBox(height: 3),
              Text(
                loading ? 'Refreshing offers...' : '${vehicles.length} bikes with active sale price',
                style: const TextStyle(color: AppColors.moss, fontSize: 13),
              ),
            ],
          ),
        ),
        IconButton.filled(
          onPressed: loading ? null : load,
          style: IconButton.styleFrom(
            backgroundColor: AppColors.maroon50,
            foregroundColor: AppColors.maroon700,
            shape: RoundedRectangleBorder(
              borderRadius: BorderRadius.circular(AppTheme.radiusMd),
              side: const BorderSide(color: AppColors.maroon100),
            ),
          ),
          icon: loading
              ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2.2))
              : const Icon(Icons.refresh_rounded, size: 22),
        ),
      ],
    );
  }

  List<Widget> _buildBody() {
    if (loading) {
      return [
        const SliverFillRemaining(
          hasScrollBody: false,
          child: Center(child: CircularProgressIndicator()),
        ),
      ];
    }
    if (error != null) {
      return [
        SliverPadding(
          padding: const EdgeInsets.all(16),
          sliver: SliverToBoxAdapter(child: ErrorPanel(message: error!, onRetry: load)),
        ),
      ];
    }
    if (vehicles.isEmpty) {
      return [
        const SliverPadding(
          padding: EdgeInsets.all(16),
          sliver: SliverToBoxAdapter(
            child: EmptyPanel(
              icon: Icons.local_offer_outlined,
              title: 'No bikes on sale',
              subtitle: 'Set a sale price on a bike to see it here.',
            ),
          ),
        ),
      ];
    }
    return [
      SliverPadding(
        padding: const EdgeInsets.symmetric(horizontal: 16),
        sliver: SliverList.separated(
          itemCount: vehicles.length,
          separatorBuilder: (_, __) => const SizedBox(height: 14),
          itemBuilder: (context, index) {
            final vehicle = vehicles[index];
            return VehicleCard(
              vehicle: vehicle,
              onTap: () => showVehicleDetails(context, widget.api, vehicle.id, load),
              onAiShare: () => shareAiGeneratedImage(context, widget.api, vehicle),
              onUpdateSalePrice: () async {
                final updated = await updateSalePriceFlow(context, widget.api, vehicle);
                if (updated) await load();
              },
            );
          },
        ),
      ),
      const SliverToBoxAdapter(child: SizedBox(height: 20)),
    ];
  }
}