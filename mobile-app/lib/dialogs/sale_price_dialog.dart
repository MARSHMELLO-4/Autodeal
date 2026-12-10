import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:shree_ganesh_autodeal_admin/core/constants/colors.dart';
import 'package:shree_ganesh_autodeal_admin/core/utils/formatters.dart';
import 'package:shree_ganesh_autodeal_admin/models/vehicle.dart';
import 'package:shree_ganesh_autodeal_admin/services/api_client.dart';

/// Lets the admin add, change, or remove a vehicle's sale price.
///
/// Returns `true` when the backend was updated so callers can refresh.
Future<bool> updateSalePriceFlow(
    BuildContext context,
    ApiClient api,
    Vehicle vehicle,
    ) async {
  final newSalePrice = await showDialog<int>(
    context: context,
    builder: (_) => _SalePriceDialog(vehicle: vehicle),
  );

  if (newSalePrice == null) return false;

  try {
    await api.updateSalePrice(vehicle.id, newSalePrice);

    if (context.mounted) {
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(
            newSalePrice == 0
                ? 'Sale removed'
                : 'Sale price updated to ${currencyFormat.format(newSalePrice)}',
          ),
        ),
      );
    }

    return true;
  } catch (error) {
    if (context.mounted) {
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(error.toString()),
          backgroundColor: AppColors.red,
        ),
      );
    }
    return false;
  }
}

class _SalePriceDialog extends StatefulWidget {
  const _SalePriceDialog({required this.vehicle});

  final Vehicle vehicle;

  @override
  State<_SalePriceDialog> createState() => _SalePriceDialogState();
}

class _SalePriceDialogState extends State<_SalePriceDialog> {
  late final TextEditingController _controller;
  final _formKey = GlobalKey<FormState>();

  @override
  void initState() {
    super.initState();
    _controller = TextEditingController(
      text: widget.vehicle.salePrice > 0
          ? widget.vehicle.salePrice.toStringAsFixed(0)
          : '',
    );
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return AlertDialog(
      title: const Text('Sale price'),
      content: Form(
        key: _formKey,
        child: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                'Listed price: ${currencyFormat.format(widget.vehicle.price)}',
                style: const TextStyle(
                  color: AppColors.moss,
                  fontSize: 12.5,
                ),
              ),
              const SizedBox(height: 14),
              TextFormField(
                controller: _controller,
                autofocus: true,
                keyboardType: TextInputType.number,
                inputFormatters: [
                  FilteringTextInputFormatter.digitsOnly,
                ],
                decoration: const InputDecoration(
                  labelText: 'Sale price',
                  prefixText: '₹ ',
                  helperText: 'Leave empty to remove the sale.',
                ),
                validator: (value) {
                  final text = value?.trim() ?? '';
                  if (text.isEmpty) return null;

                  final parsed = int.tryParse(text);
                  if (parsed == null || parsed <= 0) {
                    return 'Enter a valid sale price';
                  }
                  if (widget.vehicle.price > 0 &&
                      parsed >= widget.vehicle.price) {
                    return 'Sale price must be less than the listed price';
                  }
                  return null;
                },
              ),
            ],
          ),
        ),
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.pop(context),
          child: const Text('Cancel'),
        ),
        FilledButton(
          onPressed: () {
            if (_formKey.currentState?.validate() != true) return;
            final text = _controller.text.trim();
            Navigator.pop(context, text.isEmpty ? 0 : int.parse(text));
          },
          child: const Text('Save'),
        ),
      ],
    );
  }
}