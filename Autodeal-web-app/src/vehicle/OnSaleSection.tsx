import { BadgePercent, Tag, ArrowRight } from "lucide-react";
import { Link } from "react-router-dom";
import VehicleCard from "../vehicle/VehicleCard";
import type { VehicleModel } from "../models/vehicleModel";
import { useLanguage } from "../i18n/useLanguage";

interface Props {
  vehicles: VehicleModel[];
  loading: boolean;
  error: string;
  onOpen: (id: string) => void;
}

export default function OnSaleSection({ vehicles, loading, error, onOpen }: Props) {
  const { t } = useLanguage();

  return (
    <section className="border-y border-amber-200/70 bg-gradient-to-b from-amber-50/70 via-paper-soft to-paper-soft">
      <div className="mx-auto max-w-7xl px-4 py-8 sm:px-6 sm:py-10">
        <div className="mb-5 flex flex-col gap-3 sm:mb-7 sm:flex-row sm:items-end sm:justify-between">
          <div>
            <div className="mb-1.5 flex items-center gap-2">
              <span className="inline-flex h-7 w-7 items-center justify-center rounded-lg bg-amber-100 text-amber-700 ring-1 ring-amber-200">
                <BadgePercent size={15} />
              </span>
              <span className="text-[11px] font-bold uppercase tracking-wider text-amber-800">
                {t("sale")}
              </span>
            </div>
            <h2 className="font-display text-2xl font-extrabold tracking-tight text-ink sm:text-3xl">
              {t("onSaleSection")}
            </h2>
            <p className="mt-1 text-sm text-moss">{t("onSaleSubtitle")}</p>
          </div>

          <div className="flex items-center gap-2 self-start">
            <div className="inline-flex items-center gap-1.5 rounded-full bg-white px-3.5 py-2 text-xs font-bold text-ink ring-1 ring-amber-200 shadow-sm">
              <Tag size={13} className="text-amber-700" />
              <span>
                {vehicles.length} {t("bikesCount")}
              </span>
            </div>
            <Link
              to="/on-sale"
              className="btn-spring inline-flex items-center gap-1.5 rounded-full bg-amber-100 px-3.5 py-2 text-xs font-bold text-amber-900 ring-1 ring-amber-200 hover:bg-amber-200"
            >
              <span>View all</span>
              <ArrowRight size={13} />
            </Link>
          </div>
        </div>

        {error && (
          <div className="mb-5 rounded-2xl border border-red-200 bg-red-50 p-4 text-sm font-medium text-red-600">
            {error}
          </div>
        )}

        {loading && (
          <div className="grid grid-cols-2 gap-3 sm:gap-4 md:grid-cols-3 lg:grid-cols-3 xl:grid-cols-4">
            {Array.from({ length: 4 }).map((_, index) => (
              <div
                key={index}
                className="overflow-hidden rounded-2xl border border-hairedge bg-white p-2.5 sm:p-3 shadow-xs"
              >
                <div className="skeleton-shimmer aspect-[4/3] w-full rounded-xl" />
                <div className="mt-3 h-3 w-3/4 rounded-md bg-slate-200/80" />
                <div className="mt-1.5 h-2.5 w-1/2 rounded-md bg-slate-100" />
                <div className="mt-3 h-8 w-full rounded-xl bg-slate-200/80" />
              </div>
            ))}
          </div>
        )}

        {!loading && vehicles.length === 0 && !error && (
          <div className="rounded-3xl border border-dashed border-amber-200 bg-white/70 px-4 py-10 text-center sm:px-6">
            <div className="mx-auto mb-3 flex h-14 w-14 items-center justify-center rounded-2xl bg-amber-50 text-amber-700">
              <BadgePercent size={28} />
            </div>
            <h3 className="font-display text-lg font-bold text-ink">{t("noOnSaleBikes")}</h3>
            <p className="mx-auto mt-1 max-w-sm text-sm text-moss">{t("noOnSaleSub")}</p>
          </div>
        )}

        {!loading && vehicles.length > 0 && (
          <div className="grid grid-cols-2 gap-3 sm:gap-4 md:grid-cols-3 lg:grid-cols-3 xl:grid-cols-4">
            {vehicles.map((vehicle) => (
              <VehicleCard key={vehicle.id} vehicle={vehicle} onOpen={onOpen} />
            ))}
          </div>
        )}
      </div>
    </section>
  );
}